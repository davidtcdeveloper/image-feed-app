package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
sealed interface ImageFetchResult {
    data class Success(
        val base64Data: String,
        val mimeType: String,
        val byteCount: Int,
        val resolvedUrl: String,
    ) : ImageFetchResult

    data class Failure(
        val error: AppError,
        val message: String,
    ) : ImageFetchResult
}

@OptIn(
    ExperimentalCoroutinesApi::class,
    ExperimentalEncodingApi::class,
    kotlin.experimental.ExperimentalObjCRefinement::class,
)
@kotlin.native.HiddenFromObjC
internal class ImageFetchPipeline(
    private val cdnClientProvider: () -> HttpClient,
    private val coordinatorDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    private val encodeDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2),
) {
    private data class ImageRequestKey(
        val photoId: String,
        val widthPx: Int,
        val quality: Int,
    )

    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val inFlight = mutableMapOf<ImageRequestKey, Deferred<ImageFetchResult>>()

    fun buildCdnImageUrl(
        photo: Photo,
        widthPx: Int,
        quality: Int,
    ): String = "${photo.urls.getOptimalUrl(targetWidthPx = widthPx, quality = quality)}&fm=jpg"

    suspend fun fetchBase64Image(
        photo: Photo,
        widthPx: Int,
        quality: Int,
    ): ImageFetchResult {
        val key = ImageRequestKey(photoId = photo.id, widthPx = widthPx, quality = quality)
        val url = buildCdnImageUrl(photo = photo, widthPx = widthPx, quality = quality)

        val deferred =
            withContext(coordinatorDispatcher) {
                inFlight[key] ?: fetchScope
                    .async {
                        try {
                            executeFetch(url = url)
                        } finally {
                            withContext(NonCancellable + coordinatorDispatcher) {
                                inFlight.remove(key)
                            }
                        }
                    }.also { created ->
                        inFlight[key] = created
                    }
            }

        return deferred.await()
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun executeFetch(url: String): ImageFetchResult =
        try {
            val response = cdnClientProvider().get(url)
            val status = response.status.value
            if (!response.status.isSuccess()) {
                val appError = if (status == HTTP_NOT_FOUND) AppError.NotFound else AppError.Server(status)
                ImageFetchResult.Failure(
                    error = appError,
                    message = "Image CDN returned HTTP $status.",
                )
            } else {
                validateAndEncodeResponse(url = url, response = response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ImageFetchResult.Failure(
                error = t.toAppError(),
                message = t.message.orEmpty().ifBlank { "Failed to fetch image from CDN." },
            )
        }

    private suspend fun validateAndEncodeResponse(
        url: String,
        response: io.ktor.client.statement.HttpResponse,
    ): ImageFetchResult {
        val contentType = response.contentType()
        val contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        return when {
            contentType == null || !contentType.match(ContentType.Image.Any) ->
                ImageFetchResult.Failure(
                    error = AppError.Unknown("Unsupported content type: $contentType"),
                    message = "Image CDN returned non-image Content-Type: ${contentType ?: "missing"}.",
                )

            contentLength != null && contentLength > MAX_IMAGE_BYTES ->
                ImageFetchResult.Failure(
                    error = AppError.Unknown("Image exceeds max size"),
                    message = "Image payload ($contentLength bytes) exceeds $MAX_IMAGE_BYTES byte limit.",
                )

            else -> {
                val bytes = response.readRawBytes()
                if (bytes.size > MAX_IMAGE_BYTES) {
                    ImageFetchResult.Failure(
                        error = AppError.Unknown("Image exceeds max size"),
                        message = "Image payload (${bytes.size} bytes) exceeds $MAX_IMAGE_BYTES byte limit.",
                    )
                } else {
                    val base64 = withContext(encodeDispatcher) { Base64.encode(bytes) }
                    val mimeType = "${contentType.contentType}/${contentType.contentSubtype}"
                    ImageFetchResult.Success(
                        base64Data = base64,
                        mimeType = mimeType.ifBlank { AgentContent.DEFAULT_IMAGE_MIME_TYPE },
                        byteCount = bytes.size,
                        resolvedUrl = url,
                    )
                }
            }
        }
    }

    companion object {
        const val MAX_IMAGE_BYTES: Int = 2 * 1024 * 1024
        private const val HTTP_NOT_FOUND: Int = 404
    }
}
