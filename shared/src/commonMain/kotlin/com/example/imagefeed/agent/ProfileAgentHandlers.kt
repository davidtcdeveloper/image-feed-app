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
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun DefaultAgentCapabilityRegistry.registerProfileHandlers(deps: AgentHandlerDeps) {
    registerGetUserProfileTool(deps)
    registerGetUserPhotosTool(deps)
    registerGetUserCollectionsTool(deps)
    registerUserProfileResource(deps)
}

private fun DefaultAgentCapabilityRegistry.registerGetUserProfileTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_user_profile",
            description = "Fetch an Unsplash photographer profile and optional statistics.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("username", stringSchema("Unsplash username"))
                            put("include_stats", boolSchema("Include view/download statistics", default = true))
                        },
                    required = listOf("username"),
                ),
        ),
    ) { args ->
        withValidId(args, "username") { username ->
            val includeStats = AgentInputValidator.optionalBoolean(args, "include_stats", default = true)
            val user =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.profile().getUserProfile(username)
                }
            val stats =
                if (includeStats) {
                    fetchOptionalUserStats(deps, username)
                } else {
                    OptionalUserStats.Omitted
                }
            AgentResponse.ToolSuccess(
                listOf(AgentContent.StructuredText(encodeUserProfileJson(user, stats))),
            )
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetUserPhotosTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_user_photos",
            description = "Fetch paginated photos uploaded by an Unsplash user.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("username", stringSchema("Unsplash username"))
                            putPaginationProperties()
                            putInlineImageProperties()
                        },
                    required = listOf("username"),
                ),
        ),
    ) { args ->
        withValidId(args, "username") { username ->
            val photos =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.profile().getUserPhotos(
                        username = username,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                }
            buildPhotoListResponse(photos, args, deps)
        }
    }
}

private fun DefaultAgentCapabilityRegistry.registerGetUserCollectionsTool(deps: AgentHandlerDeps) {
    registerTool(
        AgentToolDefinition(
            name = "get_user_collections",
            description = "Fetch paginated collections created by an Unsplash user.",
            inputSchema =
                objectSchema(
                    properties =
                        buildJsonObject {
                            put("username", stringSchema("Unsplash username"))
                            putPaginationProperties()
                        },
                    required = listOf("username"),
                ),
        ),
    ) { args ->
        withValidId(args, "username") { username ->
            val collections =
                deps.concurrencyCoordinator.runMetadataCall {
                    deps.upstream.profile().getUserCollections(
                        username = username,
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

private fun DefaultAgentCapabilityRegistry.registerUserProfileResource(deps: AgentHandlerDeps) {
    registerResourceTemplate(
        AgentResourceTemplate(
            uriTemplate = "imagefeed://user/{username}",
            name = "User Profile",
            description = "Profile and stats for an Unsplash photographer.",
            mimeType = "application/json",
            pool = BackpressurePool.METADATA,
        ),
        object : AgentResourceHandler {
            override val pool: BackpressurePool = BackpressurePool.METADATA

            override suspend fun read(uri: String): AgentResponse =
                withUriSegmentId(uri, prefix = "imagefeed://user/", fieldName = "username") { username ->
                    val user =
                        deps.concurrencyCoordinator.runMetadataCall {
                            deps.upstream.profile().getUserProfile(username)
                        }
                    val stats = fetchOptionalUserStats(deps, username)
                    AgentResponse.ResourceSuccess(
                        listOf(
                            AgentResourceContent.TextResource(
                                uri = uri,
                                mimeType = "application/json",
                                text = encodeUserProfileJson(user, stats),
                            ),
                        ),
                    )
                }
        },
    )
}

@Suppress("TooGenericExceptionCaught")
private suspend fun fetchOptionalUserStats(
    deps: AgentHandlerDeps,
    username: String,
): OptionalUserStats =
    try {
        val stats =
            deps.concurrencyCoordinator.runMetadataCall {
                deps.upstream.profile().getUserStats(username)
            }
        OptionalUserStats.Available(stats)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        OptionalUserStats.Unavailable(
            t.message.orEmpty().ifBlank { "User statistics unavailable." },
        )
    }
