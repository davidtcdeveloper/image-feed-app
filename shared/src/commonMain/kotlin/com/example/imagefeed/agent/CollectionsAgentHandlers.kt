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
import com.example.imagefeed.core.agent.contract.extractPage
import com.example.imagefeed.core.agent.contract.extractPerPage
import com.example.imagefeed.core.agent.contract.optionalBoolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun DefaultAgentCapabilityRegistry.registerCollectionHandlers(deps: AgentHandlerDeps) {
    registerListCollectionsTool(deps)
    registerGetCollectionDetailsTool(deps)
    registerGetCollectionPhotosTool(deps)
    registerCollectionDetailsResource(deps)
}

private fun DefaultAgentCapabilityRegistry.registerListCollectionsTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "list_collections",
            description = "List curated Unsplash collections.",
            inputSchema =
                objectSchema(
                    properties = buildJsonObject { putPaginationProperties() },
                ),
        ),
    ) { args ->
        executeSafely {
            val collections =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.collections().getCollections(
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            val payload =
                buildJsonObject {
                    put("count", collections.size)
                    put("collections", buildJsonArray { collections.forEach { add(collectionJson(it)) } })
                }.toString()
            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText(payload)))
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetCollectionDetailsTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_collection_details",
            description = "Fetch metadata for an Unsplash collection and optional related collections.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("collection_id", stringSchema("Unsplash collection ID"))
                            put("include_related", boolSchema("Include related collections", default = false))
                        },
                    required = listOf("collection_id"),
                ),
        ),
    ) { args ->
        withValidId(args, "collection_id") { collectionId ->
            val includeRelated = AgentInputValidator.optionalBoolean(args, "include_related", default = false)
            val collection =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.collections().getCollection(collectionId)
                }
            val related =
                if (includeRelated) {
                    deps.concurrencyCoordinator.runMetadataCall {
                        deps.upstream.collections().getRelatedCollections(collectionId)
                    }
                } else {
                    emptyList()
                }
            val jsonText =
                buildJsonObject {
                    put("collection", collectionJson(collection))
                    if (includeRelated) {
                        put("related", buildJsonArray { related.forEach { add(collectionJson(it)) } })
                    }
                }.toString()
            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText(jsonText)))
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetCollectionPhotosTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_collection_photos",
            description = "Fetch paginated photos belonging to an Unsplash collection.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("collection_id", stringSchema("Unsplash collection ID"))
                            putPaginationProperties()
                            putInlineImageProperties()
                        },
                    required = listOf("collection_id"),
                ),
        ),
    ) { args ->
        withValidId(args, "collection_id") { collectionId ->
            val photos =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.collections().getCollectionPhotos(
                        id = collectionId,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            buildPhotoListResponse(photos, args, deps)
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerCollectionDetailsResource(deps: AgentHandlerDeps) {
    registerResourceTemplate(
        AgentResourceTemplate(
            uriTemplate = "imagefeed://collection/{id}",
            name = "Collection Details",
            description = "Metadata for an Unsplash collection.",
            mimeType = "application/json",
            pool = BackpressurePool.METADATA,
        ),
        object : AgentResourceHandler {
            override val pool: BackpressurePool = BackpressurePool.METADATA

            override suspend fun read(uri: String): AgentResponse =
                withUriSegmentId(
                    uri = uri,
                    prefix = "imagefeed://collection/",
                    fieldName = "collection_id",
                ) { collectionId ->
                    val collection =
                        deps.concurrencyCoordinator.runMetadataCall {
                            deps.upstream.collections().getCollection(collectionId)
                        }
                    AgentResponse.ResourceSuccess(
                        listOf(
                            AgentResourceContent.TextResource(
                                uri = uri,
                                mimeType = "application/json",
                                text = collectionJson(collection).toString(),
                            ),
                        ),
                    )
                }
        },
    )
}
