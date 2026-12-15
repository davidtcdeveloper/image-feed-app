package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentInputValidator
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import com.example.imagefeed.core.agent.contract.AgentResourceHandler
import com.example.imagefeed.core.agent.contract.AgentResourceTemplate
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.AgentToolDefinition
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.ValidationResult
import com.example.imagefeed.core.agent.contract.extractImageWidthPx
import com.example.imagefeed.core.agent.contract.extractQuality
import com.example.imagefeed.core.agent.contract.optionalBoolean
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun DefaultAgentCapabilityRegistry.registerDetailsHandlers(deps: AgentHandlerDeps) {
    registerGetPhotoDetailsTool(deps)
    registerGetPhotoImageTool(deps)
    registerPhotoDetailsResource(deps)
    registerPhotoImageResource(deps)
}

private fun DefaultAgentCapabilityRegistry.registerGetPhotoDetailsTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_photo_details",
            description = "Fetch detailed metadata, EXIF, location, tags, stats, and attribution for a photo.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("photo_id", stringSchema("Unsplash photo ID"))
                            put("force_refresh", boolSchema("Bypass in-memory cache", default = false))
                            put("include_image", boolSchema("Include a single Base64 JPEG image", default = false))
                            put(
                                "image_width_px",
                                boundedIntSchema(
                                    description = "Image width in px (64..1024, default 512)",
                                    minimum = AgentInputValidator.MIN_IMAGE_WIDTH_PX,
                                    maximum = AgentInputValidator.MAX_IMAGE_WIDTH_PX,
                                    default = AgentInputValidator.DEFAULT_IMAGE_WIDTH_PX,
                                ),
                            )
                        },
                    required = listOf("photo_id"),
                ),
        ),
    ) { args ->
        withValidId(args, "photo_id") { photoId ->
            val forceRefresh = AgentInputValidator.optionalBoolean(args, "force_refresh", default = false)
            val photo =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.details().getPhotoDetails(photoId, forceRefresh)
                }
            val stats = fetchOptionalPhotoStats(deps, photoId, forceRefresh)
            val (inlineImages, inlineImageErrors) = fetchOptionalSingleInlineImage(deps, photo, args)
            val contents = mutableListOf<AgentContent>()
            contents += AgentContent.StructuredText(encodePhotoDetailsJson(photo, stats, inlineImageErrors))
            contents += photoResourceLink(photo)
            contents += inlineImages
            AgentResponse.ToolSuccess(contents)
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetPhotoImageTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_photo_image",
            description =
                "Fetch a resized JPEG image for a photo as Base64 " +
                    "with mandatory photographer attribution.",
            inputSchema = photoImageInputSchema(),
            pool = BackpressurePool.IMAGE_FETCH,
        ),
    ) { args ->
        withValidId(args, "photo_id") { photoId ->
            val widthPx = AgentInputValidator.extractImageWidthPx(args, key = "width_px")
            val quality = AgentInputValidator.extractQuality(args)
            val photo =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.details().getPhotoDetails(photoId)
                }
            val fetched =
                deps.concurrencyCoordinator.runImageFetch {
                    deps.imageFetchPipeline().fetchBase64Image(photo, widthPx, quality)
                }
            when (fetched) {
                is ImageFetchResult.Failure -> toImageToolFailure(fetched)
                is ImageFetchResult.Success ->
                    AgentResponse.ToolSuccess(
                        listOf(
                            AgentContent.InlineImage(fetched.base64Data, fetched.mimeType),
                            AgentContent.StructuredText(
                                buildJsonObject {
                                    put("photo_id", photo.id)
                                    put("width_px", widthPx)
                                    put("quality", quality)
                                    put("byte_count", fetched.byteCount)
                                    put("attribution", attributionJson(photo))
                                }.toString(),
                            ),
                        ),
                    )
            }
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerPhotoDetailsResource(deps: AgentHandlerDeps) {
    registerResourceTemplate(
        AgentResourceTemplate(
            uriTemplate = "imagefeed://photo/{id}",
            name = "Photo Details",
            description = "Metadata, stats, and attribution for an Unsplash photo.",
            mimeType = "application/json",
            pool = BackpressurePool.METADATA,
        ),
        object : AgentResourceHandler {
            override val pool: BackpressurePool = BackpressurePool.METADATA

            override suspend fun read(uri: String): AgentResponse =
                withUriSegmentId(uri, prefix = "imagefeed://photo/", fieldName = "photo_id") { photoId ->
                    val photo =
                        deps.concurrencyCoordinator.runMetadataCall {
                            deps.upstream.details().getPhotoDetails(photoId)
                        }
                    val stats = fetchOptionalPhotoStats(deps, photoId, forceRefresh = false)
                    AgentResponse.ResourceSuccess(
                        listOf(
                            AgentResourceContent.TextResource(
                                uri = uri,
                                mimeType = "application/json",
                                text = encodePhotoDetailsJson(photo, stats),
                            ),
                        ),
                    )
                }
        },
    )
}

private fun DefaultAgentCapabilityRegistry.registerPhotoImageResource(deps: AgentHandlerDeps) {
    registerResourceTemplate(
        AgentResourceTemplate(
            uriTemplate = "imagefeed://photo/{id}/image",
            name = "Photo Image",
            description = "JPEG image blob for an Unsplash photo.",
            mimeType = AgentContent.DEFAULT_IMAGE_MIME_TYPE,
            pool = BackpressurePool.IMAGE_FETCH,
        ),
        object : AgentResourceHandler {
            override val pool: BackpressurePool = BackpressurePool.IMAGE_FETCH

            override suspend fun read(uri: String): AgentResponse {
                val rawId = uri.removePrefix("imagefeed://photo/").removeSuffix("/image")
                return when (val valid = AgentInputValidator.validateId(rawId, fieldName = "photo_id")) {
                    is ValidationResult.Invalid -> AgentResponse.ResourceNotFound(uri, valid.reason)
                    is ValidationResult.Valid ->
                        executeResourceSafely(uri) {
                            val photo =
                                deps.concurrencyCoordinator.runMetadataCall {
                                    deps.upstream.details().getPhotoDetails(valid.value)
                                }
                            val fetched =
                                deps.concurrencyCoordinator.runImageFetch {
                                    deps.imageFetchPipeline().fetchBase64Image(
                                        photo = photo,
                                        widthPx = AgentInputValidator.DEFAULT_IMAGE_WIDTH_PX,
                                        quality = AgentInputValidator.DEFAULT_QUALITY,
                                    )
                                }
                            when (fetched) {
                                is ImageFetchResult.Failure ->
                                    if (fetched.error is AppError.NotFound) {
                                        AgentResponse.ResourceNotFound(uri, fetched.message)
                                    } else {
                                        toImageToolFailure(fetched)
                                    }
                                is ImageFetchResult.Success ->
                                    AgentResponse.ResourceSuccess(
                                        listOf(
                                            AgentResourceContent.BlobResource(
                                                uri = uri,
                                                mimeType = fetched.mimeType,
                                                base64Blob = fetched.base64Data,
                                            ),
                                            AgentResourceContent.TextResource(
                                                uri = "$uri#attribution",
                                                mimeType = "application/json",
                                                text = attributionJson(photo).toString(),
                                            ),
                                        ),
                                    )
                            }
                        }
                }
            }
        },
    )
}

private fun photoImageInputSchema(): JsonObject =
    objectSchema(
        properties =
            buildJsonObject {
                put("photo_id", stringSchema("Unsplash photo ID"))
                put(
                    "width_px",
                    boundedIntSchema(
                        description = "Target width in px (64..1024, default 512)",
                        minimum = AgentInputValidator.MIN_IMAGE_WIDTH_PX,
                        maximum = AgentInputValidator.MAX_IMAGE_WIDTH_PX,
                        default = AgentInputValidator.DEFAULT_IMAGE_WIDTH_PX,
                    ),
                )
                put(
                    "quality",
                    boundedIntSchema(
                        description = "JPEG quality (10..85, default 75)",
                        minimum = AgentInputValidator.MIN_QUALITY,
                        maximum = AgentInputValidator.MAX_QUALITY,
                        default = AgentInputValidator.DEFAULT_QUALITY,
                    ),
                )
            },
        required = listOf("photo_id"),
    )

@Suppress("TooGenericExceptionCaught")
private suspend fun fetchOptionalPhotoStats(
    deps: AgentHandlerDeps,
    photoId: String,
    forceRefresh: Boolean,
): OptionalPhotoStats =
    try {
        val stats =
            deps.concurrencyCoordinator.runMetadataCall {
                deps.upstream.details().getPhotoStats(photoId, forceRefresh)
            }
        OptionalPhotoStats.Available(stats)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        OptionalPhotoStats.Unavailable(
            t.message.orEmpty().ifBlank { "Photo statistics unavailable." },
        )
    }

private suspend fun fetchOptionalSingleInlineImage(
    deps: AgentHandlerDeps,
    photo: Photo,
    args: JsonObject,
): InlineImagesBatch {
    if (!AgentInputValidator.optionalBoolean(args, "include_image", default = false)) {
        return InlineImagesBatch(images = emptyList(), failures = emptyList())
    }
    val widthPx = AgentInputValidator.extractImageWidthPx(args)
    val fetched =
        deps.concurrencyCoordinator.runImageFetch {
            deps.imageFetchPipeline().fetchBase64Image(
                photo = photo,
                widthPx = widthPx,
                quality = AgentInputValidator.DEFAULT_QUALITY,
            )
        }
    return when (fetched) {
        is ImageFetchResult.Success ->
            InlineImagesBatch(
                images = listOf(AgentContent.InlineImage(fetched.base64Data, fetched.mimeType)),
                failures = emptyList(),
            )
        is ImageFetchResult.Failure -> {
            val toolFailure = toImageToolFailure(fetched)
            InlineImagesBatch(
                images = emptyList(),
                failures =
                    listOf(
                        InlineImageFailure(
                            photoId = photo.id,
                            errorCode = toolFailure.errorCode,
                            message = toolFailure.message,
                        ),
                    ),
            )
        }
    }
}
