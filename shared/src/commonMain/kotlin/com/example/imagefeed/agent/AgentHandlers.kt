package com.example.imagefeed.agent

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.agent.contract.AgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentInputValidator
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import com.example.imagefeed.core.agent.contract.AgentResourceDefinition
import com.example.imagefeed.core.agent.contract.AgentResourceHandler
import com.example.imagefeed.core.agent.contract.AgentResourceTemplate
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.AgentToolDefinition
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.ValidationResult
import com.example.imagefeed.core.agent.contract.extractCount
import com.example.imagefeed.core.agent.contract.extractImageWidthPx
import com.example.imagefeed.core.agent.contract.extractLimit
import com.example.imagefeed.core.agent.contract.extractMaxImages
import com.example.imagefeed.core.agent.contract.extractOffset
import com.example.imagefeed.core.agent.contract.extractPage
import com.example.imagefeed.core.agent.contract.extractPerPage
import com.example.imagefeed.core.agent.contract.extractQuality
import com.example.imagefeed.core.agent.contract.optionalBoolean
import com.example.imagefeed.core.agent.contract.optionalString
import com.example.imagefeed.core.database.FavoritesRepository
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.model.Topic
import com.example.imagefeed.model.User
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.model.UserStats
import com.example.imagefeed.search.data.SearchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

private const val UTM_QUERY = "utm_source=ImageFeedApp&utm_medium=referral"

@Suppress("LongMethod", "LongParameterList", "LargeClass", "TooManyFunctions")
@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
internal object AgentHandlers {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun buildRegistry(
        feedRepository: () -> FeedRepository,
        searchRepository: () -> SearchRepository,
        photoDetailsRepository: () -> PhotoDetailsRepository,
        collectionsRepository: () -> CollectionsRepository,
        profileRepository: () -> ProfileRepository,
        favoritesRepository: () -> FavoritesRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ): AgentCapabilityRegistry =
        DefaultAgentCapabilityRegistry().apply {
            registerFeedTools(feedRepository, imageFetchPipeline)
            registerSearchTools(searchRepository, imageFetchPipeline)
            registerDetailsTools(photoDetailsRepository, imageFetchPipeline)
            registerCollectionTools(collectionsRepository, imageFetchPipeline)
            registerProfileTools(profileRepository, imageFetchPipeline)
            registerFavoriteTools(favoritesRepository)
            registerResources(
                feedRepository = feedRepository,
                photoDetailsRepository = photoDetailsRepository,
                collectionsRepository = collectionsRepository,
                profileRepository = profileRepository,
                favoritesRepository = favoritesRepository,
                imageFetchPipeline = imageFetchPipeline,
            )
        }

    private fun DefaultAgentCapabilityRegistry.registerFeedTools(
        feedRepository: () -> FeedRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
        registerTool(
            AgentToolDefinition(
                name = "get_editorial_feed",
                description = "Fetch paginated editorial photos from the Unsplash feed.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                                put("include_images", boolSchema("Include up to max_images inline Base64 thumbnails"))
                                put("max_images", intSchema("Max inline images (0..3, default 0)"))
                                put("image_width_px", intSchema("Inline image width in px (64..1024, default 512)"))
                            },
                    ),
            ),
        ) { args ->
            executeSafely {
                val photos =
                    feedRepository().getPhotos(
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                buildPhotoListResponse(photos, args, imageFetchPipeline)
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "list_topics",
                description = "List curated Unsplash topics.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                            },
                    ),
            ),
        ) { args ->
            executeSafely {
                val topics =
                    feedRepository().getTopics(
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                AgentResponse.ToolSuccess(
                    listOf(AgentContent.StructuredText(encodeTopicsJson(topics))),
                )
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "get_topic_photos",
                description = "Fetch photos for a given Unsplash topic slug or ID.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("topic_slug", stringSchema("Topic slug or ID"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                                put("include_images", boolSchema("Include inline Base64 thumbnails"))
                                put("max_images", intSchema("Max inline images (0..3, default 0)"))
                                put("image_width_px", intSchema("Inline image width in px (64..1024, default 512)"))
                            },
                        required = listOf("topic_slug"),
                    ),
            ),
        ) { args ->
            withValidId(args, "topic_slug") { topicSlug ->
                val photos =
                    feedRepository().getTopicPhotos(
                        idOrSlug = topicSlug,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                buildPhotoListResponse(photos, args, imageFetchPipeline)
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "get_random_photos",
                description = "Fetch random Unsplash photos optionally filtered by query and orientation.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("query", stringSchema("Optional search filter"))
                                put("orientation", stringSchema("Optional orientation: landscape, portrait, squarish"))
                                put("count", intSchema("Number of photos (1..10, default 1)"))
                                put("include_images", boolSchema("Include inline Base64 thumbnails"))
                                put("max_images", intSchema("Max inline images (0..3, default 0)"))
                                put("image_width_px", intSchema("Inline image width in px (64..1024, default 512)"))
                            },
                    ),
            ),
        ) { args ->
            executeSafely {
                val query = AgentInputValidator.optionalString(args, "query").ifBlank { null }
                val orientation = AgentInputValidator.optionalString(args, "orientation").ifBlank { null }
                val count = AgentInputValidator.extractCount(args)
                val photos =
                    feedRepository().getRandomPhotos(
                        orientation = orientation,
                        query = query,
                        count = count,
                    )
                buildPhotoListResponse(photos, args, imageFetchPipeline)
            }
        }
    }

    private fun DefaultAgentCapabilityRegistry.registerSearchTools(
        searchRepository: () -> SearchRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
        registerTool(
            AgentToolDefinition(
                name = "search_photos",
                description = "Search Unsplash photos by keyword and optional filters.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("query", stringSchema("Search query"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                                put("order_by", stringSchema("Optional sort: relevant or latest"))
                                put("color", stringSchema("Optional color filter"))
                                put("orientation", stringSchema("Optional orientation: landscape, portrait, squarish"))
                                put("content_filter", stringSchema("Optional safety filter: low or high"))
                                put("include_images", boolSchema("Include inline Base64 thumbnails"))
                                put("max_images", intSchema("Max inline images (0..3, default 0)"))
                                put("image_width_px", intSchema("Inline image width in px (64..1024, default 512)"))
                            },
                        required = listOf("query"),
                    ),
            ),
        ) { args ->
            withRequiredString(args, "query") { query ->
                val result =
                    searchRepository().searchPhotos(
                        query = query,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                        orderBy = AgentInputValidator.optionalString(args, "order_by").ifBlank { null },
                        color = AgentInputValidator.optionalString(args, "color").ifBlank { null },
                        orientation = AgentInputValidator.optionalString(args, "orientation").ifBlank { null },
                        contentFilter = AgentInputValidator.optionalString(args, "content_filter").ifBlank { null },
                    )
                buildSearchPhotosResponse(result, args, imageFetchPipeline)
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "search_collections",
                description = "Search Unsplash collections by keyword.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("query", stringSchema("Search query"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                            },
                        required = listOf("query"),
                    ),
            ),
        ) { args ->
            withRequiredString(args, "query") { query ->
                val result =
                    searchRepository().searchCollections(
                        query = query,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                AgentResponse.ToolSuccess(
                    listOf(AgentContent.StructuredText(encodeSearchCollectionsJson(result))),
                )
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "search_users",
                description = "Search Unsplash photographers/users by keyword.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("query", stringSchema("Search query"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                            },
                        required = listOf("query"),
                    ),
            ),
        ) { args ->
            withRequiredString(args, "query") { query ->
                val result =
                    searchRepository().searchUsers(
                        query = query,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                AgentResponse.ToolSuccess(
                    listOf(AgentContent.StructuredText(encodeSearchUsersJson(result))),
                )
            }
        }
    }

    private fun DefaultAgentCapabilityRegistry.registerDetailsTools(
        photoDetailsRepository: () -> PhotoDetailsRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
        registerTool(
            AgentToolDefinition(
                name = "get_photo_details",
                description = "Fetch detailed metadata, EXIF, location, tags, stats, and attribution for a photo.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("photo_id", stringSchema("Unsplash photo ID"))
                                put("force_refresh", boolSchema("Bypass in-memory cache"))
                                put("include_image", boolSchema("Include a single Base64 JPEG image"))
                                put("image_width_px", intSchema("Image width in px (64..1024, default 512)"))
                            },
                        required = listOf("photo_id"),
                    ),
            ),
        ) { args ->
            withValidId(args, "photo_id") { photoId ->
                val forceRefresh = AgentInputValidator.optionalBoolean(args, "force_refresh", default = false)
                val (photo, stats) =
                    coroutineScope {
                        val photoDeferred = async { photoDetailsRepository().getPhotoDetails(photoId, forceRefresh) }
                        val statsDeferred = async { photoDetailsRepository().getPhotoStats(photoId, forceRefresh) }
                        photoDeferred.await() to statsDeferred.await()
                    }
                val contents = mutableListOf<AgentContent>()
                contents += AgentContent.StructuredText(encodePhotoDetailsJson(photo, stats))
                contents += photoResourceLink(photo)
                if (AgentInputValidator.optionalBoolean(args, "include_image", default = false)) {
                    val widthPx = AgentInputValidator.extractImageWidthPx(args)
                    val fetched =
                        imageFetchPipeline().fetchBase64Image(
                            photo = photo,
                            widthPx = widthPx,
                            quality = AgentInputValidator.DEFAULT_QUALITY,
                        )
                    if (fetched is ImageFetchResult.Success) {
                        contents += AgentContent.InlineImage(fetched.base64Data, fetched.mimeType)
                    }
                }
                AgentResponse.ToolSuccess(contents)
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "get_photo_image",
                description =
                    "Fetch a resized JPEG image for a photo as Base64 " +
                        "with mandatory photographer attribution.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("photo_id", stringSchema("Unsplash photo ID"))
                                put("width_px", intSchema("Target width in px (64..1024, default 512)"))
                                put("quality", intSchema("JPEG quality (10..85, default 75)"))
                            },
                        required = listOf("photo_id"),
                    ),
                pool = BackpressurePool.IMAGE_FETCH,
            ),
        ) { args ->
            withValidId(args, "photo_id") { photoId ->
                val widthPx = AgentInputValidator.extractImageWidthPx(args, key = "width_px")
                val quality = AgentInputValidator.extractQuality(args)
                val photo = photoDetailsRepository().getPhotoDetails(photoId)
                when (val fetched = imageFetchPipeline().fetchBase64Image(photo, widthPx, quality)) {
                    is ImageFetchResult.Failure -> AgentResponse.fromAppError(fetched.error)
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

    private fun DefaultAgentCapabilityRegistry.registerCollectionTools(
        collectionsRepository: () -> CollectionsRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
        registerTool(
            AgentToolDefinition(
                name = "list_collections",
                description = "List curated Unsplash collections.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                            },
                    ),
            ),
        ) { args ->
            executeSafely {
                val collections =
                    collectionsRepository().getCollections(
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                AgentResponse.ToolSuccess(
                    listOf(AgentContent.StructuredText(encodeCollectionsJson(collections))),
                )
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "get_collection_details",
                description = "Fetch metadata for an Unsplash collection and optional related collections.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("collection_id", stringSchema("Unsplash collection ID"))
                                put("include_related", boolSchema("Include related collections"))
                            },
                        required = listOf("collection_id"),
                    ),
            ),
        ) { args ->
            withValidId(args, "collection_id") { collectionId ->
                val includeRelated = AgentInputValidator.optionalBoolean(args, "include_related", default = false)
                val (collection, related) =
                    coroutineScope {
                        val collectionDeferred = async { collectionsRepository().getCollection(collectionId) }
                        val relatedDeferred =
                            if (includeRelated) {
                                async { collectionsRepository().getRelatedCollections(collectionId) }
                            } else {
                                null
                            }
                        collectionDeferred.await() to relatedDeferred?.await().orEmpty()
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

        registerTool(
            AgentToolDefinition(
                name = "get_collection_photos",
                description = "Fetch paginated photos belonging to an Unsplash collection.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("collection_id", stringSchema("Unsplash collection ID"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                                put("include_images", boolSchema("Include inline Base64 thumbnails"))
                                put("max_images", intSchema("Max inline images (0..3, default 0)"))
                                put("image_width_px", intSchema("Inline image width in px (64..1024, default 512)"))
                            },
                        required = listOf("collection_id"),
                    ),
            ),
        ) { args ->
            withValidId(args, "collection_id") { collectionId ->
                val photos =
                    collectionsRepository().getCollectionPhotos(
                        id = collectionId,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                buildPhotoListResponse(photos, args, imageFetchPipeline)
            }
        }
    }

    private fun DefaultAgentCapabilityRegistry.registerProfileTools(
        profileRepository: () -> ProfileRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
        registerTool(
            AgentToolDefinition(
                name = "get_user_profile",
                description = "Fetch an Unsplash photographer profile and optional statistics.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("username", stringSchema("Unsplash username"))
                                put("include_stats", boolSchema("Include view/download statistics (default true)"))
                            },
                        required = listOf("username"),
                    ),
            ),
        ) { args ->
            withValidId(args, "username") { username ->
                val includeStats = AgentInputValidator.optionalBoolean(args, "include_stats", default = true)
                val (user, stats) =
                    coroutineScope {
                        val userDeferred = async { profileRepository().getUserProfile(username) }
                        val statsDeferred =
                            if (includeStats) {
                                async { profileRepository().getUserStats(username) }
                            } else {
                                null
                            }
                        userDeferred.await() to statsDeferred?.await()
                    }
                AgentResponse.ToolSuccess(
                    listOf(AgentContent.StructuredText(encodeUserProfileJson(user, stats))),
                )
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "get_user_photos",
                description = "Fetch paginated photos uploaded by an Unsplash user.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("username", stringSchema("Unsplash username"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                                put("include_images", boolSchema("Include inline Base64 thumbnails"))
                                put("max_images", intSchema("Max inline images (0..3, default 0)"))
                                put("image_width_px", intSchema("Inline image width in px (64..1024, default 512)"))
                            },
                        required = listOf("username"),
                    ),
            ),
        ) { args ->
            withValidId(args, "username") { username ->
                val photos =
                    profileRepository().getUserPhotos(
                        username = username,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                buildPhotoListResponse(photos, args, imageFetchPipeline)
            }
        }

        registerTool(
            AgentToolDefinition(
                name = "get_user_collections",
                description = "Fetch paginated collections created by an Unsplash user.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("username", stringSchema("Unsplash username"))
                                put("page", intSchema("Page number (>= 1, default 1)"))
                                put("per_page", intSchema("Items per page (1..20, default 10)"))
                            },
                        required = listOf("username"),
                    ),
            ),
        ) { args ->
            withValidId(args, "username") { username ->
                val collections =
                    profileRepository().getUserCollections(
                        username = username,
                        page = AgentInputValidator.extractPage(args),
                        perPage = AgentInputValidator.extractPerPage(args),
                    )
                AgentResponse.ToolSuccess(
                    listOf(AgentContent.StructuredText(encodeCollectionsJson(collections))),
                )
            }
        }
    }

    private fun DefaultAgentCapabilityRegistry.registerFavoriteTools(favoritesRepository: () -> FavoritesRepository) {
        registerTool(
            AgentToolDefinition(
                name = "list_favorites",
                description = "List locally bookmarked favorite photos from the device database.",
                inputSchema =
                    objectSchema(
                        properties =
                            buildJsonObject {
                                put("limit", intSchema("Max items to return (1..50, default 20)"))
                                put("offset", intSchema("Offset into favorites list (>= 0, default 0)"))
                            },
                    ),
                pool = BackpressurePool.LOCAL_FAVORITES,
            ),
        ) { args ->
            executeSafely {
                val limit = AgentInputValidator.extractLimit(args)
                val offset = AgentInputValidator.extractOffset(args)
                val allFavorites = favoritesRepository().observeFavoritePhotos().first()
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
            withValidId(args, "photo_id") { photoId ->
                val photo = favoritesRepository().getFavoriteById(photoId)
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

    private fun DefaultAgentCapabilityRegistry.registerResources(
        feedRepository: () -> FeedRepository,
        photoDetailsRepository: () -> PhotoDetailsRepository,
        collectionsRepository: () -> CollectionsRepository,
        profileRepository: () -> ProfileRepository,
        favoritesRepository: () -> FavoritesRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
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
                    executeResourceSafely(uri) {
                        val favorites = favoritesRepository().observeFavoritePhotos().first()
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
                            feedRepository().getTopics(
                                page = 1,
                                perPage = AgentInputValidator.DEFAULT_PER_PAGE,
                            )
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
                        val (photo, stats) =
                            coroutineScope {
                                val photoDeferred = async { photoDetailsRepository().getPhotoDetails(photoId) }
                                val statsDeferred = async { photoDetailsRepository().getPhotoStats(photoId) }
                                photoDeferred.await() to statsDeferred.await()
                            }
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
                                val photo = photoDetailsRepository().getPhotoDetails(valid.value)
                                when (
                                    val fetched =
                                        imageFetchPipeline().fetchBase64Image(
                                            photo = photo,
                                            widthPx = AgentInputValidator.DEFAULT_IMAGE_WIDTH_PX,
                                            quality = AgentInputValidator.DEFAULT_QUALITY,
                                        )
                                ) {
                                    is ImageFetchResult.Failure ->
                                        if (fetched.error is AppError.NotFound) {
                                            AgentResponse.ResourceNotFound(uri, fetched.message)
                                        } else {
                                            AgentResponse.fromAppError(fetched.error)
                                        }
                                    is ImageFetchResult.Success ->
                                        AgentResponse.ResourceSuccess(
                                            listOf(
                                                AgentResourceContent.BlobResource(
                                                    uri = uri,
                                                    mimeType = fetched.mimeType,
                                                    base64Blob = fetched.base64Data,
                                                ),
                                            ),
                                        )
                                }
                            }
                    }
                }
            },
        )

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
                        val collection = collectionsRepository().getCollection(collectionId)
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
                        val (user, stats) =
                            coroutineScope {
                                val userDeferred = async { profileRepository().getUserProfile(username) }
                                val statsDeferred = async { profileRepository().getUserStats(username) }
                                userDeferred.await() to statsDeferred.await()
                            }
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

    private suspend fun withValidId(
        args: JsonObject,
        key: String,
        block: suspend (String) -> AgentResponse,
    ): AgentResponse =
        when (val validation = AgentInputValidator.requireValidId(args, key)) {
            is ValidationResult.Invalid ->
                AgentResponse.ToolFailure(message = validation.reason, errorCode = "INVALID_PARAMS")
            is ValidationResult.Valid -> executeSafely { block(validation.value) }
        }

    private suspend fun withRequiredString(
        args: JsonObject,
        key: String,
        block: suspend (String) -> AgentResponse,
    ): AgentResponse =
        when (val validation = AgentInputValidator.requireNonBlankString(args, key)) {
            is ValidationResult.Invalid ->
                AgentResponse.ToolFailure(message = validation.reason, errorCode = "INVALID_PARAMS")
            is ValidationResult.Valid -> executeSafely { block(validation.value) }
        }

    private suspend fun withUriSegmentId(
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
    private suspend fun executeSafely(block: suspend () -> AgentResponse): AgentResponse =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AgentResponse.fromAppError(t.toAppError())
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun executeResourceSafely(
        uri: String,
        block: suspend () -> AgentResponse,
    ): AgentResponse =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val appError = t.toAppError()
            if (appError is AppError.NotFound) {
                AgentResponse.ResourceNotFound(uri, "Resource not found: $uri")
            } else {
                AgentResponse.fromAppError(appError)
            }
        }

    private suspend fun buildPhotoListResponse(
        photos: List<Photo>,
        args: JsonObject,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ): AgentResponse.ToolSuccess {
        val jsonText =
            buildJsonObject {
                put("count", photos.size)
                put("photos", buildJsonArray { photos.forEach { add(photoSummaryJson(it)) } })
            }.toString()
        val contents = mutableListOf<AgentContent>(AgentContent.StructuredText(jsonText))
        photos.forEach { contents += photoResourceLink(it) }
        appendInlineImages(contents, photos, args, imageFetchPipeline)
        return AgentResponse.ToolSuccess(contents)
    }

    private suspend fun buildSearchPhotosResponse(
        response: SearchResponse<Photo>,
        args: JsonObject,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ): AgentResponse.ToolSuccess {
        val jsonText =
            buildJsonObject {
                put("total", response.total)
                put("total_pages", response.totalPages)
                put("results", buildJsonArray { response.results.forEach { add(photoSummaryJson(it)) } })
            }.toString()
        val contents = mutableListOf<AgentContent>(AgentContent.StructuredText(jsonText))
        response.results.forEach { contents += photoResourceLink(it) }
        appendInlineImages(contents, response.results, args, imageFetchPipeline)
        return AgentResponse.ToolSuccess(contents)
    }

    private suspend fun appendInlineImages(
        contents: MutableList<AgentContent>,
        photos: List<Photo>,
        args: JsonObject,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ) {
        val includeImages = AgentInputValidator.optionalBoolean(args, "include_images", default = false)
        if (!includeImages) return
        val maxImages = AgentInputValidator.extractMaxImages(args)
        if (maxImages <= 0) return
        val widthPx = AgentInputValidator.extractImageWidthPx(args)
        val pipeline = imageFetchPipeline()
        photos.take(maxImages).forEach { photo ->
            val fetched =
                pipeline.fetchBase64Image(
                    photo = photo,
                    widthPx = widthPx,
                    quality = AgentInputValidator.DEFAULT_QUALITY,
                )
            if (fetched is ImageFetchResult.Success) {
                contents += AgentContent.InlineImage(fetched.base64Data, fetched.mimeType)
            }
        }
    }

    private fun photoResourceLink(photo: Photo): AgentContent.ResourceLink =
        AgentContent.ResourceLink(
            uri = "imagefeed://photo/${photo.id}/image",
            name = photo.altDescription ?: photo.description ?: "Photo ${photo.id}",
            description = "Photo by ${photo.user.name} (@${photo.user.username})",
            mimeType = AgentContent.DEFAULT_IMAGE_MIME_TYPE,
        )

    private fun photoSummaryJson(photo: Photo): JsonObject =
        buildJsonObject {
            put("id", photo.id)
            put("width", photo.width)
            put("height", photo.height)
            photo.color?.let { put("color", it) }
            photo.description?.let { put("description", it) }
            photo.altDescription?.let { put("alt_description", it) }
            put("urls", json.encodeToJsonElement(photo.urls))
            put("attribution", attributionJson(photo))
        }

    private fun encodePhotoDetailsJson(
        photo: Photo,
        stats: PhotoStats,
    ): String =
        buildJsonObject {
            put("photo", json.encodeToJsonElement(photo))
            put("stats", json.encodeToJsonElement(stats))
            put("attribution", attributionJson(photo))
        }.toString()

    private fun encodeTopicsJson(topics: List<Topic>): String =
        buildJsonObject {
            put("count", topics.size)
            put("topics", json.encodeToJsonElement(topics))
        }.toString()

    private fun encodeCollectionsJson(collections: List<PhotoCollection>): String =
        buildJsonObject {
            put("count", collections.size)
            put("collections", buildJsonArray { collections.forEach { add(collectionJson(it)) } })
        }.toString()

    private fun collectionJson(collection: PhotoCollection): JsonObject =
        buildJsonObject {
            put("id", collection.id)
            put("title", collection.title)
            collection.description?.let { put("description", it) }
            put("total_photos", collection.totalPhotos)
            put("user", userSummaryJson(collection.user))
            collection.coverPhoto?.let { put("cover_photo", photoSummaryJson(it)) }
            collection.previewPhotos?.let { put("preview_photos", json.encodeToJsonElement(it)) }
        }

    private fun encodeSearchCollectionsJson(response: SearchResponse<CollectionSummary>): String =
        buildJsonObject {
            put("total", response.total)
            put("total_pages", response.totalPages)
            put("results", json.encodeToJsonElement(response.results))
        }.toString()

    private fun encodeSearchUsersJson(response: SearchResponse<User>): String =
        buildJsonObject {
            put("total", response.total)
            put("total_pages", response.totalPages)
            put("results", buildJsonArray { response.results.forEach { add(userSummaryJson(it)) } })
        }.toString()

    private fun encodeUserProfileJson(
        user: User,
        stats: UserStats?,
    ): String =
        buildJsonObject {
            put("user", userSummaryJson(user))
            stats?.let { put("stats", json.encodeToJsonElement(it)) }
        }.toString()

    private fun userSummaryJson(user: User): JsonObject =
        buildJsonObject {
            put("id", user.id)
            put("username", user.username)
            put("name", user.name)
            user.bio?.let { put("bio", it) }
            user.location?.let { put("location", it) }
            user.totalLikes?.let { put("total_likes", it) }
            user.totalPhotos?.let { put("total_photos", it) }
            user.totalCollections?.let { put("total_collections", it) }
            put("profile_url", appendReferral(user.links.html))
            put("profile_image", json.encodeToJsonElement(user.profileImage))
        }

    private fun attributionJson(photo: Photo): JsonObject =
        buildJsonObject {
            put("photographer_name", photo.user.name)
            put("photographer_username", photo.user.username)
            put("photographer_profile_url", appendReferral(photo.user.links.html))
            put("photo_url", appendReferral(photo.links.html))
        }

    private fun appendReferral(url: String): String =
        if (url.contains("utm_source=")) {
            url
        } else {
            val separator = if (url.contains("?")) "&" else "?"
            "$url$separator$UTM_QUERY"
        }

    private fun objectSchema(
        properties: JsonObject,
        required: List<String> = emptyList(),
    ): JsonObject =
        buildJsonObject {
            put("type", "object")
            put("properties", properties)
            if (required.isNotEmpty()) {
                put(
                    "required",
                    buildJsonArray {
                        required.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    },
                )
            }
        }

    private fun stringSchema(description: String): JsonElement =
        buildJsonObject {
            put("type", "string")
            put("description", description)
        }

    private fun intSchema(description: String): JsonElement =
        buildJsonObject {
            put("type", "integer")
            put("description", description)
        }

    private fun boolSchema(description: String): JsonElement =
        buildJsonObject {
            put("type", "boolean")
            put("description", description)
        }
}
