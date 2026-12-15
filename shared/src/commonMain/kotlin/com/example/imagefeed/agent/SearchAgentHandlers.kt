package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentInputValidator
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.AgentToolDefinition
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.OptionalValidationResult
import com.example.imagefeed.core.agent.contract.UnsplashColor
import com.example.imagefeed.core.agent.contract.UnsplashContentFilter
import com.example.imagefeed.core.agent.contract.UnsplashOrderBy
import com.example.imagefeed.core.agent.contract.UnsplashOrientation
import com.example.imagefeed.core.agent.contract.extractPage
import com.example.imagefeed.core.agent.contract.extractPerPage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private sealed interface SearchPhotoFiltersResult {
    data class Valid(
        val orderBy: OptionalValidationResult<UnsplashOrderBy>,
        val color: OptionalValidationResult<UnsplashColor>,
        val orientation: OptionalValidationResult<UnsplashOrientation>,
        val contentFilter: OptionalValidationResult<UnsplashContentFilter>,
    ) : SearchPhotoFiltersResult

    data class Invalid(
        val reason: String,
    ) : SearchPhotoFiltersResult
}

internal fun DefaultAgentCapabilityRegistry.registerSearchHandlers(deps: AgentHandlerDeps) {
    registerSearchPhotosTool(deps)
    registerSearchCollectionsTool(deps)
    registerSearchUsersTool(deps)
}

private fun DefaultAgentCapabilityRegistry.registerSearchPhotosTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "search_photos",
            description = "Search Unsplash photos by keyword and optional filters.",
            inputSchema = searchPhotosInputSchema(),
        ),
    ) { args ->
        when (val filters = validateSearchPhotoFilters(args)) {
            is SearchPhotoFiltersResult.Invalid ->
                AgentResponse.ToolFailure(message = filters.reason, errorCode = "INVALID_PARAMS")
            is SearchPhotoFiltersResult.Valid ->
                withRequiredString(args, "query") { query ->
                    val result =
                        deps.concurrencyCoordinator.runMetadataCall {
                            deps.upstream.search().searchPhotos(
                                query = query,
                                page = AgentInputValidator.extractPage(args),
                                perPage = AgentInputValidator.extractPerPage(args),
                                orderBy = (filters.orderBy as? OptionalValidationResult.Valid)?.value?.wireValue,
                                color = (filters.color as? OptionalValidationResult.Valid)?.value?.wireValue,
                                orientation =
                                    (filters.orientation as? OptionalValidationResult.Valid)?.value?.wireValue,
                                contentFilter =
                                    (filters.contentFilter as? OptionalValidationResult.Valid)?.value?.wireValue,
                            )
                        }
                    buildSearchPhotosResponse(result, args, deps)
                }
        }
    }
}

private fun searchPhotosInputSchema(): JsonObject =
    objectSchema(
        properties =
            buildJsonObject {
                put("query", stringSchema("Search query"))
                putPaginationProperties()
                put(
                    "order_by",
                    enumStringSchema(
                        description = "Optional sort: relevant or latest",
                        values = UnsplashOrderBy.entries.map { it.wireValue },
                    ),
                )
                put(
                    "color",
                    enumStringSchema(
                        description = "Optional color filter",
                        values = UnsplashColor.entries.map { it.wireValue },
                    ),
                )
                put(
                    "orientation",
                    enumStringSchema(
                        description = "Optional orientation: landscape, portrait, squarish",
                        values = UnsplashOrientation.entries.map { it.wireValue },
                    ),
                )
                put(
                    "content_filter",
                    enumStringSchema(
                        description = "Optional safety filter: low or high",
                        values = UnsplashContentFilter.entries.map { it.wireValue },
                    ),
                )
                putInlineImageProperties()
            },
        required = listOf("query"),
    )

private fun validateSearchPhotoFilters(args: JsonObject): SearchPhotoFiltersResult {
    val orderBy = AgentInputValidator.validateOrderBy(args)
    val color = AgentInputValidator.validateColor(args)
    val orientation = AgentInputValidator.validateOrientation(args)
    val contentFilter = AgentInputValidator.validateContentFilter(args)
    val firstInvalid =
        listOf(orderBy, color, orientation, contentFilter)
            .filterIsInstance<OptionalValidationResult.Invalid>()
            .firstOrNull()
    return if (firstInvalid != null) {
        SearchPhotoFiltersResult.Invalid(firstInvalid.reason)
    } else {
        SearchPhotoFiltersResult.Valid(
            orderBy = orderBy,
            color = color,
            orientation = orientation,
            contentFilter = contentFilter,
        )
    }
}

private fun DefaultAgentCapabilityRegistry.registerSearchCollectionsTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "search_collections",
            description = "Search Unsplash collections by keyword.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("query", stringSchema("Search query"))
                            putPaginationProperties()
                        },
                    required = listOf("query"),
                ),
        ),
    ) { args ->
        withRequiredString(args, "query") { query ->
            val result =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.search().searchCollections(
                        query = query,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            AgentResponse.ToolSuccess(
                listOf(AgentContent.StructuredText(encodeSearchCollectionsJson(result))),
            )
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerSearchUsersTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "search_users",
            description = "Search Unsplash photographers/users by keyword.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("query", stringSchema("Search query"))
                            putPaginationProperties()
                        },
                    required = listOf("query"),
                ),
        ),
    ) { args ->
        withRequiredString(args, "query") { query ->
            val result =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.search().searchUsers(
                        query = query,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            val payload =
                buildJsonObject {
                    put("total", result.total)
                    put("total_pages", result.totalPages)
                    put("results", buildJsonArray { result.results.forEach { add(userSummaryJson(it)) } })
                }.toString()
            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText(payload)))
        }
    }
}
