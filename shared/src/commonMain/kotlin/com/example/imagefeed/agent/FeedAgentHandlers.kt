package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentInputValidator
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import com.example.imagefeed.core.agent.contract.AgentResourceDefinition
import com.example.imagefeed.core.agent.contract.AgentResourceHandler
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.AgentToolAnnotations
import com.example.imagefeed.core.agent.contract.AgentToolDefinition
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.OptionalValidationResult
import com.example.imagefeed.core.agent.contract.UnsplashOrientation
import com.example.imagefeed.core.agent.contract.extractCount
import com.example.imagefeed.core.agent.contract.extractPage
import com.example.imagefeed.core.agent.contract.extractPerPage
import com.example.imagefeed.core.agent.contract.optionalString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun DefaultAgentCapabilityRegistry.registerFeedHandlers(deps: AgentHandlerDeps) {
    registerEditorialFeedTool(deps)
    registerListTopicsTool(deps)
    registerGetTopicPhotosTool(deps)
    registerGetRandomPhotosTool(deps)
    registerTopicsResource(deps)
}

private fun DefaultAgentCapabilityRegistry.registerEditorialFeedTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_editorial_feed",
            description = "Fetch paginated editorial photos from the Unsplash feed.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            putPaginationProperties()
                            putInlineImageProperties()
                        },
                ),
        ),
    ) { args ->
        executeSafely {
            val photos =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.feed().getPhotos(
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            buildPhotoListResponse(photos, args, deps)
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerListTopicsTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "list_topics",
            description = "List curated Unsplash topics.",
            inputSchema =
                objectSchema(
                    properties = buildJsonObject { putPaginationProperties() },
                ),
        ),
    ) { args ->
        executeSafely {
            val topics =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.feed().getTopics(
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            AgentResponse.ToolSuccess(
                listOf(AgentContent.StructuredText(encodeTopicsJson(topics))),
            )
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetTopicPhotosTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_topic_photos",
            description = "Fetch photos for a given Unsplash topic slug or ID.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("topic_slug", stringSchema("Topic slug or ID"))
                            putPaginationProperties()
                            putInlineImageProperties()
                        },
                    required = listOf("topic_slug"),
                ),
        ),
    ) { args ->
        withValidId(args, "topic_slug") { topicSlug ->
            val photos =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.feed().getTopicPhotos(
                        idOrSlug = topicSlug,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            buildPhotoListResponse(photos, args, deps)
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetRandomPhotosTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_random_photos",
            description = "Fetch random Unsplash photos optionally filtered by query and orientation.",
            inputSchema = randomPhotosInputSchema(),
            annotations =
                AgentToolAnnotations(
                    readOnlyHint = true,
                    destructiveHint = false,
                    idempotentHint = false,
                ),
        ),
    ) { args ->
        when (val orientationResult = AgentInputValidator.validateOrientation(args)) {
            is OptionalValidationResult.Invalid ->
                AgentResponse.ToolFailure(
                    message = orientationResult.reason,
                    errorCode = "INVALID_PARAMS",
                )
            else ->
                executeSafely {
                    val query = AgentInputValidator.optionalString(args, "query").ifBlank { null }
                    val orientation =
                        (orientationResult as? OptionalValidationResult.Valid)?.value?.wireValue
                    val count = AgentInputValidator.extractCount(args)
                    val photos =
                        deps.concurrencyCoordinator.runMetadataCall {
                            deps.upstream.feed().getRandomPhotos(
                                orientation = orientation,
                                query = query,
                                count = count,
                            )
                        }
                    buildPhotoListResponse(photos, args, deps)
                }
        }
    }
}

private fun randomPhotosInputSchema(): JsonObject =
    objectSchema(
        properties =
            buildJsonObject {
                put("query", stringSchema("Optional search filter"))
                put(
                    "orientation",
                    enumStringSchema(
                        description = "Optional orientation: landscape, portrait, squarish",
                        values = UnsplashOrientation.entries.map { it.wireValue },
                    ),
                )
                put(
                    "count",
                    boundedIntSchema(
                        description = "Number of photos (1..10, default 1)",
                        minimum = AgentInputValidator.MIN_COUNT,
                        maximum = AgentInputValidator.MAX_COUNT,
                        default = AgentInputValidator.DEFAULT_COUNT,
                    ),
                )
                putInlineImageProperties()
            },
    )

private fun DefaultAgentCapabilityRegistry.registerTopicsResource(deps: AgentHandlerDeps) {
    registerResource(
        AgentResourceDefinition(
            uri = "imagefeed://topics",
            name = "Topics",
            description = "Curated Unsplash topics.",
            mimeType = "application/json",
            pool = BackpressurePool.METADATA,
        ),
        object : AgentResourceHandler {
            override val pool: BackpressurePool = BackpressurePool.METADATA

            override suspend fun read(uri: String): AgentResponse =
                executeResourceSafely(uri) {
                    val topics =
                        deps.concurrencyCoordinator.runMetadataCall {
                            deps.upstream.feed().getTopics(
                                page = AgentInputValidator.DEFAULT_PAGE,
                                perPage = AgentInputValidator.DEFAULT_PER_PAGE,
                            )
                        }
                    AgentResponse.ResourceSuccess(
                        listOf(
                            AgentResourceContent.TextResource(
                                uri = uri,
                                mimeType = "application/json",
                                text = encodeTopicsJson(topics),
                            ),
                        ),
                    )
                }
        },
    )
}
