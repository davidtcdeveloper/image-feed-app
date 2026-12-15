package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentInputValidator
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import com.example.imagefeed.core.agent.contract.AgentResourceDefinition
import com.example.imagefeed.core.agent.contract.AgentResourceHandler
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.AgentToolDefinition
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.ValidationResult
import com.example.imagefeed.core.agent.contract.extractLimit
import com.example.imagefeed.core.agent.contract.extractOffset
import com.example.imagefeed.model.AppError
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun DefaultAgentCapabilityRegistry.registerFavoriteHandlers(deps: AgentHandlerDeps) {
    registerListFavoritesTool(deps)
    registerGetFavoriteTool(deps)
    registerFavoritesResource(deps)
}

private fun DefaultAgentCapabilityRegistry.registerListFavoritesTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "list_favorites",
            description = "List locally bookmarked favorite photos from the device database.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put(
                                "limit",
                                boundedIntSchema(
                                    description = "Max items to return (1..50, default 20)",
                                    minimum = AgentInputValidator.MIN_LIMIT,
                                    maximum = AgentInputValidator.MAX_LIMIT,
                                    default = AgentInputValidator.DEFAULT_LIMIT,
                                ),
                            )
                            put(
                                "offset",
                                minIntSchema(
                                    description = "Offset into favorites list (>= 0, default 0)",
                                    minimum = AgentInputValidator.MIN_OFFSET,
                                    default = AgentInputValidator.DEFAULT_OFFSET,
                                ),
                            )
                        },
                ),
            pool = BackpressurePool.LOCAL_FAVORITES,
        ),
    ) { args ->
        executeLocalSafely {
            val limit = AgentInputValidator.extractLimit(args)
            val offset = AgentInputValidator.extractOffset(args)
            val allFavorites = deps.favorites().observeFavoritePhotos().first()
            val sliced = allFavorites.drop(offset).take(limit)
            val payload =
                buildJsonObject {
                    put("total", allFavorites.size)
                    put("limit", limit)
                    put("offset", offset)
                    put("photos", buildJsonArray { sliced.forEach { add(photoSummaryJson(it)) } })
                }.toString()
            val links = sliced.map(::photoResourceLink)
            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText(payload)) + links)
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetFavoriteTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_favorite",
            description = "Fetch a single locally bookmarked favorite photo by ID.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("photo_id", stringSchema("Unsplash photo ID"))
                        },
                    required = listOf("photo_id"),
                ),
            pool = BackpressurePool.LOCAL_FAVORITES,
        ),
    ) { args ->
        when (val validation = AgentInputValidator.requireValidId(args, "photo_id")) {
            is ValidationResult.Invalid ->
                AgentResponse.ToolFailure(message = validation.reason, errorCode = "INVALID_PARAMS")
            is ValidationResult.Valid ->
                executeLocalSafely {
                    val photo = deps.favorites().getFavoriteById(validation.value)
                    if (photo == null) {
                        AgentResponse.fromAppError(AppError.NotFound)
                    } else {
                        AgentResponse.ToolSuccess(
                            listOf(
                                AgentContent.StructuredText(photoSummaryJson(photo).toString()),
                                photoResourceLink(photo),
                            ),
                        )
                    }
                }
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerFavoritesResource(deps: AgentHandlerDeps) {
    registerResource(
        AgentResourceDefinition(
            uri = "imagefeed://favorites",
            name = "Favorites",
            description = "Locally bookmarked favorite photos.",
            mimeType = "application/json",
            pool = BackpressurePool.LOCAL_FAVORITES,
        ),
        object : AgentResourceHandler {
            override val pool: BackpressurePool = BackpressurePool.LOCAL_FAVORITES

            override suspend fun read(uri: String): AgentResponse =
                executeLocalSafely {
                    val favorites = deps.favorites().observeFavoritePhotos().first()
                    val text =
                        buildJsonObject {
                            put("total", favorites.size)
                            put("photos", buildJsonArray { favorites.forEach { add(photoSummaryJson(it)) } })
                        }.toString()
                    AgentResponse.ResourceSuccess(
                        listOf(AgentResourceContent.TextResource(uri, "application/json", text)),
                    )
                }
        },
    )
}
