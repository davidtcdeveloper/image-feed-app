package com.example.imagefeed.agent

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentInputValidator
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.ValidationResult
import com.example.imagefeed.core.agent.contract.extractImageWidthPx
import com.example.imagefeed.core.agent.contract.extractMaxImages
import com.example.imagefeed.core.agent.contract.optionalBoolean
import com.example.imagefeed.core.database.FavoritesRepository
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.model.UserStats
import com.example.imagefeed.search.data.SearchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class AgentUpstreamRepos(
    val feed: () -> FeedRepository,
    val search: () -> SearchRepository,
    val details: () -> PhotoDetailsRepository,
    val collections: () -> CollectionsRepository,
    val profile: () -> ProfileRepository,
)

internal class AgentHandlerDeps(
    val upstream: AgentUpstreamRepos,
    val favorites: () -> FavoritesRepository,
    val imageFetchPipeline: () -> ImageFetchPipeline,
    val concurrencyCoordinator: AgentConcurrencyCoordinator = AgentConcurrencyCoordinator(),
)

internal data class InlineImageFailure(
    val photoId: String,
    val errorCode: String,
    val message: String,
)

internal data class InlineImagesBatch(
    val images: List<AgentContent.InlineImage>,
    val failures: List<InlineImageFailure>,
)

internal sealed interface OptionalPhotoStats {
    data class Available(
        val stats: PhotoStats,
    ) : OptionalPhotoStats

    data class Unavailable(
        val reason: String,
    ) : OptionalPhotoStats
}

internal sealed interface OptionalUserStats {
    data object Omitted : OptionalUserStats

    data class Available(
        val stats: UserStats,
    ) : OptionalUserStats

    data class Unavailable(
        val reason: String,
    ) : OptionalUserStats
}

internal suspend fun withValidId(
    args: JsonObject,
    key: String,
    block: suspend (String) -> AgentResponse,
): AgentResponse =
    when (val validation = AgentInputValidator.requireValidId(args, key)) {
        is ValidationResult.Invalid ->
            AgentResponse.ToolFailure(message = validation.reason, errorCode = "INVALID_PARAMS")
        is ValidationResult.Valid -> executeSafely { block(validation.value) }
    }

internal suspend fun withRequiredString(
    args: JsonObject,
    key: String,
    block: suspend (String) -> AgentResponse,
): AgentResponse =
    when (val validation = AgentInputValidator.requireNonBlankString(args, key)) {
        is ValidationResult.Invalid ->
            AgentResponse.ToolFailure(message = validation.reason, errorCode = "INVALID_PARAMS")
        is ValidationResult.Valid -> executeSafely { block(validation.value) }
    }

internal suspend fun withUriSegmentId(
    uri: String,
    prefix: String,
    fieldName: String,
    block: suspend (String) -> AgentResponse,
): AgentResponse {
    val raw = uri.removePrefix(prefix)
    return when (val valid = AgentInputValidator.validateId(raw, fieldName = fieldName)) {
        is ValidationResult.Invalid -> AgentResponse.ResourceNotFound(uri, valid.reason)
        is ValidationResult.Valid -> executeResourceSafely(uri) { block(valid.value) }
    }
}

@Suppress("TooGenericExceptionCaught")
internal suspend fun executeSafely(block: suspend () -> AgentResponse): AgentResponse =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: AgentRateLimitedException) {
        AgentResponse.ToolFailure(
            message = e.message.orEmpty().ifBlank { "Upstream rate limit reached." },
            errorCode = "RATE_LIMITED",
        )
    } catch (t: Throwable) {
        AgentResponse.fromAppError(t.toAppError())
    }

@Suppress("TooGenericExceptionCaught")
internal suspend fun executeResourceSafely(
    uri: String,
    block: suspend () -> AgentResponse,
): AgentResponse =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: AgentRateLimitedException) {
        AgentResponse.ToolFailure(
            message = e.message.orEmpty().ifBlank { "Upstream rate limit reached." },
            errorCode = "RATE_LIMITED",
        )
    } catch (t: Throwable) {
        val appError = t.toAppError()
        if (appError is AppError.NotFound) {
            AgentResponse.ResourceNotFound(uri, "Resource not found: $uri")
        } else {
            AgentResponse.fromAppError(appError)
        }
    }

@Suppress("TooGenericExceptionCaught")
internal suspend fun executeLocalSafely(block: suspend () -> AgentResponse): AgentResponse =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AgentResponse.ToolFailure(
            message = t.message.orEmpty().ifBlank { "Local favorites storage error." },
            errorCode = "LOCAL_STORAGE_ERROR",
        )
    }

internal fun toImageToolFailure(failure: ImageFetchResult.Failure): AgentResponse.ToolFailure {
    val base = AgentResponse.fromAppError(failure.error)
    return base.copy(message = failure.message.ifBlank { base.message })
}

internal suspend fun fetchInlineImages(
    photos: List<Photo>,
    args: JsonObject,
    deps: AgentHandlerDeps,
): InlineImagesBatch {
    val includeImages = AgentInputValidator.optionalBoolean(args, "include_images", default = false)
    val maxImages = AgentInputValidator.extractMaxImages(args)
    if (!includeImages || maxImages <= 0) {
        return InlineImagesBatch(images = emptyList(), failures = emptyList())
    }
    val widthPx = AgentInputValidator.extractImageWidthPx(args)
    val pipeline = deps.imageFetchPipeline()
    val images = mutableListOf<AgentContent.InlineImage>()
    val failures = mutableListOf<InlineImageFailure>()
    photos.take(maxImages).forEach { photo ->
        val fetched =
            deps.concurrencyCoordinator.runImageFetch {
                pipeline.fetchBase64Image(
                    photo = photo,
                    widthPx = widthPx,
                    quality = AgentInputValidator.DEFAULT_QUALITY,
                )
            }
        when (fetched) {
            is ImageFetchResult.Success ->
                images += AgentContent.InlineImage(fetched.base64Data, fetched.mimeType)
            is ImageFetchResult.Failure -> {
                val toolFailure = toImageToolFailure(fetched)
                failures +=
                    InlineImageFailure(
                        photoId = photo.id,
                        errorCode = toolFailure.errorCode,
                        message = toolFailure.message,
                    )
            }
        }
    }
    return InlineImagesBatch(images = images, failures = failures)
}

internal suspend fun buildPhotoListResponse(
    photos: List<Photo>,
    args: JsonObject,
    deps: AgentHandlerDeps,
): AgentResponse.ToolSuccess {
    val batch = fetchInlineImages(photos, args, deps)
    val jsonText =
        buildJsonObject {
            put("count", photos.size)
            put("photos", buildJsonArray { photos.forEach { add(photoSummaryJson(it)) } })
            if (batch.failures.isNotEmpty()) {
                put(
                    "inline_image_errors",
                    buildJsonArray {
                        batch.failures.forEach { failure ->
                            add(
                                buildJsonObject {
                                    put("photo_id", failure.photoId)
                                    put("error_code", failure.errorCode)
                                    put("message", failure.message)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
    val contents = mutableListOf<AgentContent>(AgentContent.StructuredText(jsonText))
    photos.forEach { contents += photoResourceLink(it) }
    contents += batch.images
    return AgentResponse.ToolSuccess(contents)
}

internal suspend fun buildSearchPhotosResponse(
    response: SearchResponse<Photo>,
    args: JsonObject,
    deps: AgentHandlerDeps,
): AgentResponse.ToolSuccess {
    val batch = fetchInlineImages(response.results, args, deps)
    val jsonText =
        buildJsonObject {
            put("total", response.total)
            put("total_pages", response.totalPages)
            put("results", buildJsonArray { response.results.forEach { add(photoSummaryJson(it)) } })
            if (batch.failures.isNotEmpty()) {
                put(
                    "inline_image_errors",
                    buildJsonArray {
                        batch.failures.forEach { failure ->
                            add(
                                buildJsonObject {
                                    put("photo_id", failure.photoId)
                                    put("error_code", failure.errorCode)
                                    put("message", failure.message)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
    val contents = mutableListOf<AgentContent>(AgentContent.StructuredText(jsonText))
    response.results.forEach { contents += photoResourceLink(it) }
    contents += batch.images
    return AgentResponse.ToolSuccess(contents)
}
