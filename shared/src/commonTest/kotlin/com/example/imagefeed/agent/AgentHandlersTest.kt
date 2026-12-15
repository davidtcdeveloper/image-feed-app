package com.example.imagefeed.agent

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.agent.backpressure.BackpressureController
import com.example.imagefeed.core.agent.contract.AgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.ResourceLookupResult
import com.example.imagefeed.core.agent.contract.ToolLookupResult
import com.example.imagefeed.core.database.FavoritesRepository
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.model.Social
import com.example.imagefeed.model.StatMetric
import com.example.imagefeed.model.Topic
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.model.UserStats
import com.example.imagefeed.search.data.SearchRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AgentHandlersTest {
    private val sampleUser =
        User(
            id = "u1",
            username = "alice",
            name = "Alice Smith",
            portfolioUrl = "https://alice.example.com",
            profileImage = ProfileImage("s", "m", "l"),
            links = UserLinks("self", "https://unsplash.com/@alice", "photos"),
            social =
                Social(
                    instagramUsername = "alice_ig",
                    twitterUsername = "alice_tw",
                    portfolioUrl = "https://alice.example.com",
                ),
        )

    private fun photoWithId(id: String): Photo =
        Photo(
            id = id,
            width = 1000,
            height = 800,
            urls =
                PhotoUrls(
                    raw = "https://images.unsplash.com/photo-$id?ixid=XYZ99",
                    full = "https://images.unsplash.com/photo-$id?ixid=XYZ99",
                    regular = "https://images.unsplash.com/photo-$id?ixid=XYZ99",
                    small = "https://images.unsplash.com/photo-$id?ixid=XYZ99",
                    thumb = "https://images.unsplash.com/photo-$id?ixid=XYZ99",
                ),
            user = sampleUser,
            links =
                PhotoLinks(
                    selfLink = "https://api.unsplash.com/photos/$id",
                    html = "https://unsplash.com/photos/$id",
                    download = "https://unsplash.com/photos/$id/download",
                    downloadLocation = "https://api.unsplash.com/photos/$id/download",
                ),
        )

    private val samplePhoto = photoWithId("p1")
    private val sampleTopic = Topic(id = "t1", slug = "nature", title = "Nature", totalPhotos = 42)
    private val sampleCollection =
        PhotoCollection(id = "c1", title = "Mountains", totalPhotos = 12, user = sampleUser)

    private fun createRegistry(
        throwOnDetails: Throwable? = null,
        favoriteById: Photo? = samplePhoto,
        imageStatus: HttpStatusCode = HttpStatusCode.OK,
        concurrencyCoordinator: AgentConcurrencyCoordinator = AgentConcurrencyCoordinator(),
        throwOnPhotoStats: Boolean = false,
        throwOnUserStats: Boolean = false,
        throwOnFavorites: Boolean = false,
        metadataDelayMs: Long = 0L,
        imageDelayMs: Long = 0L,
        pipelineDispatcher: CoroutineDispatcher = Dispatchers.Default,
        onMetadataEnter: () -> Unit = {},
        onMetadataExit: () -> Unit = {},
        onImageEnter: () -> Unit = {},
        onImageExit: () -> Unit = {},
    ): AgentCapabilityRegistry {
        val favorites =
            object : FavoritesRepository {
                override fun observeIsFavorite(photoId: String) = kotlinx.coroutines.flow.flowOf(false)

                override fun observeFavoritePhotos() =
                    if (throwOnFavorites) {
                        kotlinx.coroutines.flow.flow { throw IllegalStateException("SQLite disk error") }
                    } else {
                        kotlinx.coroutines.flow.flowOf(listOf(samplePhoto))
                    }

                override suspend fun getFavoriteById(photoId: String): Photo? {
                    if (throwOnFavorites) throw IllegalStateException("SQLite disk error")
                    return if (favoriteById?.id == photoId) favoriteById else null
                }

                override suspend fun isFavorite(photoId: String): Boolean = false

                override suspend fun toggleFavorite(photo: Photo): Boolean = false

                override suspend fun removeFavorite(photoId: String) = Unit
            }

        val mockEngine =
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = pipelineDispatcher
                    addHandler {
                        onImageEnter()
                        try {
                            if (imageDelayMs > 0L) delay(imageDelayMs)
                            respond(
                                content = byteArrayOf(10, 20, 30),
                                status = imageStatus,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                            )
                        } finally {
                            onImageExit()
                        }
                    }
                },
            )
        val pipeline =
            ImageFetchPipeline(
                cdnClientProvider = { HttpClient(mockEngine) },
                coordinatorDispatcher = pipelineDispatcher,
                encodeDispatcher = pipelineDispatcher,
                fetchDispatcher = pipelineDispatcher,
            )

        val upstream =
            AgentUpstreamRepos(
                feed = {
                    object : FeedRepository {
                        override suspend fun getPhotos(
                            page: Int,
                            perPage: Int,
                        ) = listOf(samplePhoto)

                        override suspend fun getRandomPhotos(
                            orientation: String?,
                            query: String?,
                            count: Int?,
                        ) = listOf(samplePhoto)

                        override suspend fun getTopics(
                            page: Int,
                            perPage: Int,
                        ) = listOf(sampleTopic)

                        override suspend fun getTopicPhotos(
                            idOrSlug: String,
                            page: Int,
                            perPage: Int,
                        ) = listOf(samplePhoto)
                    }
                },
                search = {
                    object : SearchRepository {
                        override suspend fun searchPhotos(
                            query: String,
                            page: Int,
                            perPage: Int,
                            orderBy: String?,
                            color: String?,
                            orientation: String?,
                            contentFilter: String?,
                        ) = SearchResponse(1, 1, listOf(samplePhoto))

                        override suspend fun searchCollections(
                            query: String,
                            page: Int,
                            perPage: Int,
                        ) = SearchResponse(
                            1,
                            1,
                            listOf(CollectionSummary("c1", "Mountains", totalPhotos = 12, user = sampleUser)),
                        )

                        override suspend fun searchUsers(
                            query: String,
                            page: Int,
                            perPage: Int,
                        ) = SearchResponse(1, 1, listOf(sampleUser))
                    }
                },
                details = {
                    object : PhotoDetailsRepository {
                        override suspend fun getPhotoDetails(
                            id: String,
                            forceRefresh: Boolean,
                        ): Photo {
                            onMetadataEnter()
                            try {
                                if (metadataDelayMs > 0L) delay(metadataDelayMs)
                                throwOnDetails?.let { throw it }
                                return photoWithId(id)
                            } finally {
                                onMetadataExit()
                            }
                        }

                        override suspend fun getPhotoStats(
                            id: String,
                            forceRefresh: Boolean,
                        ): PhotoStats {
                            onMetadataEnter()
                            try {
                                if (metadataDelayMs > 0L) delay(metadataDelayMs)
                                if (throwOnPhotoStats) throw IllegalStateException("Stats unavailable")
                                return PhotoStats(id = id, downloads = StatMetric(100), views = StatMetric(5000))
                            } finally {
                                onMetadataExit()
                            }
                        }
                    }
                },
                collections = {
                    object : CollectionsRepository {
                        override suspend fun getCollections(
                            page: Int,
                            perPage: Int,
                        ) = listOf(sampleCollection)

                        override suspend fun getCollection(id: String): PhotoCollection {
                            onMetadataEnter()
                            try {
                                if (metadataDelayMs > 0L) delay(metadataDelayMs)
                                return sampleCollection
                            } finally {
                                onMetadataExit()
                            }
                        }

                        override suspend fun getCollectionPhotos(
                            id: String,
                            page: Int,
                            perPage: Int,
                        ) = listOf(samplePhoto)

                        override suspend fun getRelatedCollections(id: String): List<PhotoCollection> {
                            onMetadataEnter()
                            try {
                                if (metadataDelayMs > 0L) delay(metadataDelayMs)
                                return listOf(sampleCollection)
                            } finally {
                                onMetadataExit()
                            }
                        }
                    }
                },
                profile = {
                    object : ProfileRepository {
                        override suspend fun getUserProfile(username: String): User {
                            onMetadataEnter()
                            try {
                                if (metadataDelayMs > 0L) delay(metadataDelayMs)
                                return sampleUser
                            } finally {
                                onMetadataExit()
                            }
                        }

                        override suspend fun getUserPhotos(
                            username: String,
                            page: Int,
                            perPage: Int,
                        ) = listOf(samplePhoto)

                        override suspend fun getUserLikes(
                            username: String,
                            page: Int,
                            perPage: Int,
                        ) = listOf(samplePhoto)

                        override suspend fun getUserCollections(
                            username: String,
                            page: Int,
                            perPage: Int,
                        ) = listOf(sampleCollection)

                        override suspend fun getUserStats(username: String): UserStats {
                            onMetadataEnter()
                            try {
                                if (metadataDelayMs > 0L) delay(metadataDelayMs)
                                if (throwOnUserStats) throw IllegalStateException("User stats unavailable")
                                return UserStats(username = username, downloads = StatMetric(200), views = StatMetric(9000))
                            } finally {
                                onMetadataExit()
                            }
                        }
                    }
                },
            )

        return AgentHandlers.buildRegistry(
            AgentHandlerDeps(
                upstream = upstream,
                favorites = { favorites },
                imageFetchPipeline = { pipeline },
                concurrencyCoordinator = concurrencyCoordinator,
            ),
        )
    }

    @Test
    fun `all 17 tools are read-only and execute with attribution and ixid intact`() =
        runTest {
            val registry = createRegistry()
            val tools = registry.listTools()
            assertEquals(17, tools.size)
            tools.forEach {
                assertTrue(it.annotations.readOnlyHint)
                assertEquals(false, it.annotations.destructiveHint)
                assertEquals(it.name != "get_random_photos", it.annotations.idempotentHint)
            }

            val toolCalls =
                listOf(
                    "get_editorial_feed" to
                        buildJsonObject {
                            put("include_images", true)
                            put("max_images", 1)
                        },
                    "list_topics" to JsonObject(emptyMap()),
                    "get_topic_photos" to buildJsonObject { put("topic_slug", "nature") },
                    "get_random_photos" to buildJsonObject { put("count", 1) },
                    "search_photos" to buildJsonObject { put("query", "mountain") },
                    "search_collections" to buildJsonObject { put("query", "mountain") },
                    "search_users" to buildJsonObject { put("query", "alice") },
                    "get_photo_details" to
                        buildJsonObject {
                            put("photo_id", "p1")
                            put("include_image", true)
                        },
                    "get_photo_image" to buildJsonObject { put("photo_id", "p1") },
                    "list_collections" to JsonObject(emptyMap()),
                    "get_collection_details" to
                        buildJsonObject {
                            put("collection_id", "c1")
                            put("include_related", true)
                        },
                    "get_collection_photos" to buildJsonObject { put("collection_id", "c1") },
                    "get_user_profile" to buildJsonObject { put("username", "alice") },
                    "get_user_photos" to buildJsonObject { put("username", "alice") },
                    "get_user_collections" to buildJsonObject { put("username", "alice") },
                    "list_favorites" to JsonObject(emptyMap()),
                )

            toolCalls.forEach { (name, args) ->
                val found = assertIs<ToolLookupResult.Found>(registry.findTool(name))
                val response = found.handler.execute(args)
                assertIs<AgentResponse.ToolSuccess>(response, "Expected ToolSuccess for $name")
            }

            // Verify get_photo_image returns InlineImage + StructuredText with referral & attribution
            val imageTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_photo_image"))
            val imgRes = assertIs<AgentResponse.ToolSuccess>(imageTool.handler.execute(buildJsonObject { put("photo_id", "p1") }))
            assertIs<AgentContent.InlineImage>(imgRes.content[0])
            val text = assertIs<AgentContent.StructuredText>(imgRes.content[1]).text
            assertTrue(text.contains("utm_source=ImageFeedApp&utm_medium=referral"))
            assertTrue(text.contains("Alice Smith"))

            // Verify get_editorial_feed preserves ixid in urls
            val feedTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_editorial_feed"))
            val feedRes = assertIs<AgentResponse.ToolSuccess>(feedTool.handler.execute(JsonObject(emptyMap())))
            val feedText = assertIs<AgentContent.StructuredText>(feedRes.content[0]).text
            assertTrue(feedText.contains("ixid=XYZ99"))
        }

    @Test
    fun `all 6 resources and templates resolve cleanly`() =
        runTest {
            val registry = createRegistry()
            val uris =
                listOf(
                    "imagefeed://favorites",
                    "imagefeed://topics",
                    "imagefeed://photo/p1",
                    "imagefeed://photo/p1/image",
                    "imagefeed://collection/c1",
                    "imagefeed://user/alice",
                )

            uris.forEach { uri ->
                val found = assertIs<ResourceLookupResult.Found>(registry.findResource(uri))
                val response = found.handler.read(uri)
                val success = assertIs<AgentResponse.ResourceSuccess>(response, "Expected ResourceSuccess for $uri")
                if (uri.endsWith("/image")) {
                    assertEquals(2, success.contents.size)
                    assertIs<AgentResourceContent.BlobResource>(success.contents[0])
                    val attr = assertIs<AgentResourceContent.TextResource>(success.contents[1])
                    assertEquals("imagefeed://photo/p1/image#attribution", attr.uri)
                    assertTrue(attr.text.contains("Alice Smith"))
                    assertTrue(attr.text.contains("utm_source=ImageFeedApp&utm_medium=referral"))
                } else {
                    assertIs<AgentResourceContent.TextResource>(success.contents.first())
                }
            }
        }

    @Test
    fun `invalid IDs and upstream 429 errors return structured ToolFailure`() =
        runTest {
            val registry = createRegistry(throwOnDetails = Exception("Unsplash API Error (Status 429): Rate Limit Exceeded"))

            val detailsTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_photo_details"))
            val invalidRes =
                assertIs<AgentResponse.ToolFailure>(
                    detailsTool.handler.execute(buildJsonObject { put("photo_id", "../etc/passwd") }),
                )
            assertEquals("INVALID_PARAMS", invalidRes.errorCode)

            val rateLimitRes =
                assertIs<AgentResponse.ToolFailure>(
                    detailsTool.handler.execute(buildJsonObject { put("photo_id", "p1") }),
                )
            assertEquals("SERVER_429", rateLimitRes.errorCode)
            assertTrue(rateLimitRes.triggersRateLimitCooldown)

            val favTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_favorite"))
            val hitRes =
                assertIs<AgentResponse.ToolSuccess>(
                    favTool.handler.execute(buildJsonObject { put("photo_id", "p1") }),
                )
            assertTrue(assertIs<AgentContent.StructuredText>(hitRes.content[0]).text.contains("p1"))

            val notFoundRes =
                assertIs<AgentResponse.ToolFailure>(
                    favTool.handler.execute(buildJsonObject { put("photo_id", "missing_1") }),
                )
            assertEquals("NOT_FOUND", notFoundRes.errorCode)

            val notFoundImageRegistry = createRegistry(imageStatus = HttpStatusCode.NotFound)
            val imageResource =
                assertIs<ResourceLookupResult.Found>(
                    notFoundImageRegistry.findResource("imagefeed://photo/p1/image"),
                )
            assertIs<AgentResponse.ResourceNotFound>(
                imageResource.handler.read("imagefeed://photo/p1/image"),
            )
        }

    @Test
    fun `schemas include enum minimum maximum and default constraints`() =
        runTest {
            val registry = createRegistry()
            val toolsByName = registry.listTools().associateBy { it.name }

            val searchProps = toolsByName.getValue("search_photos").inputSchema["properties"]!!.jsonObject
            listOf("order_by", "color", "orientation", "content_filter").forEach { key ->
                assertTrue(searchProps[key]!!.jsonObject.containsKey("enum"), "Missing enum on search_photos.$key")
            }
            assertTrue(searchProps["page"]!!.jsonObject.containsKey("minimum"))
            assertTrue(searchProps["page"]!!.jsonObject.containsKey("default"))
            assertTrue(searchProps["per_page"]!!.jsonObject.containsKey("minimum"))
            assertTrue(searchProps["per_page"]!!.jsonObject.containsKey("maximum"))
            assertTrue(searchProps["per_page"]!!.jsonObject.containsKey("default"))
            assertTrue(searchProps["max_images"]!!.jsonObject.containsKey("maximum"))

            val randomProps = toolsByName.getValue("get_random_photos").inputSchema["properties"]!!.jsonObject
            assertTrue(randomProps["orientation"]!!.jsonObject.containsKey("enum"))
            assertTrue(randomProps["count"]!!.jsonObject.containsKey("minimum"))
            assertTrue(randomProps["count"]!!.jsonObject.containsKey("maximum"))
            assertTrue(randomProps["count"]!!.jsonObject.containsKey("default"))

            val feedProps = toolsByName.getValue("get_editorial_feed").inputSchema["properties"]!!.jsonObject
            assertTrue(feedProps["page"]!!.jsonObject.containsKey("minimum"))
            assertTrue(feedProps["page"]!!.jsonObject.containsKey("default"))
            assertTrue(feedProps["per_page"]!!.jsonObject.containsKey("minimum"))
            assertTrue(feedProps["per_page"]!!.jsonObject.containsKey("maximum"))
            assertTrue(feedProps["per_page"]!!.jsonObject.containsKey("default"))

            val favoritesProps = toolsByName.getValue("list_favorites").inputSchema["properties"]!!.jsonObject
            assertTrue(favoritesProps["limit"]!!.jsonObject.containsKey("minimum"))
            assertTrue(favoritesProps["limit"]!!.jsonObject.containsKey("maximum"))
            assertTrue(favoritesProps["limit"]!!.jsonObject.containsKey("default"))
            assertTrue(favoritesProps["offset"]!!.jsonObject.containsKey("minimum"))
            assertTrue(favoritesProps["offset"]!!.jsonObject.containsKey("default"))
        }

    @Test
    fun `invalid enum params return INVALID_PARAMS`() =
        runTest {
            val registry = createRegistry()
            val searchTool = assertIs<ToolLookupResult.Found>(registry.findTool("search_photos"))

            val invalidCases =
                listOf(
                    "order_by" to "popular",
                    "color" to "neon_pink",
                    "orientation" to "diagonal",
                    "content_filter" to "extreme",
                )
            invalidCases.forEach { (key, badValue) ->
                val res =
                    assertIs<AgentResponse.ToolFailure>(
                        searchTool.handler.execute(
                            buildJsonObject {
                                put("query", "nature")
                                put(key, badValue)
                            },
                        ),
                    )
                assertEquals("INVALID_PARAMS", res.errorCode, "Expected INVALID_PARAMS for $key=$badValue")
            }

            val randomTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_random_photos"))
            val randomInvalid =
                assertIs<AgentResponse.ToolFailure>(
                    randomTool.handler.execute(buildJsonObject { put("orientation", "diagonal") }),
                )
            assertEquals("INVALID_PARAMS", randomInvalid.errorCode)
        }

    @Test
    fun `cross-pool concurrency limits never exceed IMAGE_FETCH 2 or METADATA 3`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val coordinator = AgentConcurrencyCoordinator(stateDispatcher = dispatcher)
            var activeMetadata = 0
            var maxMetadata = 0
            var activeImages = 0
            var maxImages = 0

            val registry =
                createRegistry(
                    concurrencyCoordinator = coordinator,
                    metadataDelayMs = 50L,
                    imageDelayMs = 50L,
                    pipelineDispatcher = dispatcher,
                    onMetadataEnter = {
                        activeMetadata++
                        if (activeMetadata > maxMetadata) maxMetadata = activeMetadata
                    },
                    onMetadataExit = { activeMetadata-- },
                    onImageEnter = {
                        activeImages++
                        if (activeImages > maxImages) maxImages = activeImages
                    },
                    onImageExit = { activeImages-- },
                )

            val photoDetails = assertIs<ToolLookupResult.Found>(registry.findTool("get_photo_details"))
            val collectionDetails = assertIs<ToolLookupResult.Found>(registry.findTool("get_collection_details"))
            val userProfile = assertIs<ToolLookupResult.Found>(registry.findTool("get_user_profile"))
            val photoImage = assertIs<ToolLookupResult.Found>(registry.findTool("get_photo_image"))
            val photoRes = assertIs<ResourceLookupResult.Found>(registry.findResource("imagefeed://photo/p1"))
            val userRes = assertIs<ResourceLookupResult.Found>(registry.findResource("imagefeed://user/alice"))

            val jobs =
                mutableListOf<Deferred<AgentResponse>>(
                    async { photoDetails.handler.execute(buildJsonObject { put("photo_id", "p1") }) },
                    async {
                        collectionDetails.handler.execute(
                            buildJsonObject {
                                put("collection_id", "c1")
                                put("include_related", true)
                            },
                        )
                    },
                    async {
                        userProfile.handler.execute(
                            buildJsonObject {
                                put("username", "alice")
                                put("include_stats", true)
                            },
                        )
                    },
                    async { photoRes.handler.read("imagefeed://photo/p2") },
                    async { userRes.handler.read("imagefeed://user/alice") },
                )
            for (idx in 1..5) {
                jobs += async { photoImage.handler.execute(buildJsonObject { put("photo_id", "img_$idx") }) }
            }

            jobs.awaitAll()

            assertTrue(
                maxMetadata in 1..BackpressureController.DEFAULT_METADATA_PERMITS,
                "Expected maxMetadata in 1..${BackpressureController.DEFAULT_METADATA_PERMITS}, was $maxMetadata",
            )
            assertTrue(
                maxImages in 1..BackpressureController.DEFAULT_IMAGE_FETCH_PERMITS,
                "Expected maxImages in 1..${BackpressureController.DEFAULT_IMAGE_FETCH_PERMITS}, was $maxImages",
            )
        }

    @Test
    fun `CDN 429 and 403 trigger cooldown and annotate inline_image_errors`() =
        runTest {
            listOf(HttpStatusCode.TooManyRequests, HttpStatusCode.Forbidden).forEach { status ->
                val controller = BackpressureController()
                val coordinator = AgentConcurrencyCoordinator()
                coordinator.attachBackpressureController(controller)
                val registry =
                    createRegistry(
                        imageStatus = status,
                        concurrencyCoordinator = coordinator,
                    )

                val feedTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_editorial_feed"))
                val res =
                    assertIs<AgentResponse.ToolSuccess>(
                        feedTool.handler.execute(
                            buildJsonObject {
                                put("include_images", true)
                                put("max_images", 1)
                            },
                        ),
                    )
                assertTrue(controller.isCooldownActive(), "Expected cooldown active for CDN $status")
                assertTrue(coordinator.isCooldownActive(), "Expected coordinator cooldown active for CDN $status")

                val jsonText = assertIs<AgentContent.StructuredText>(res.content[0]).text
                val root = Json.parseToJsonElement(jsonText).jsonObject
                val errors = root["inline_image_errors"]!!.jsonArray
                assertEquals(1, errors.size)
                assertEquals("p1", errors[0].jsonObject["photo_id"]?.toString()?.trim('"'))
            }
        }

    @Test
    fun `get_photo_image and image resource preserve specific error message on failure`() =
        runTest {
            val registry = createRegistry(imageStatus = HttpStatusCode.InternalServerError)

            val imageTool = assertIs<ToolLookupResult.Found>(registry.findTool("get_photo_image"))
            val toolFailure =
                assertIs<AgentResponse.ToolFailure>(
                    imageTool.handler.execute(buildJsonObject { put("photo_id", "p1") }),
                )
            assertTrue(toolFailure.message.contains("500"))

            val imageResource =
                assertIs<ResourceLookupResult.Found>(
                    registry.findResource("imagefeed://photo/p1/image"),
                )
            val resourceFailure =
                assertIs<AgentResponse.ToolFailure>(
                    imageResource.handler.read("imagefeed://photo/p1/image"),
                )
            assertTrue(resourceFailure.message.contains("500"))
        }

    @Test
    fun `optional stats failures degrade gracefully with stats_error`() =
        runTest {
            val registry = createRegistry(throwOnPhotoStats = true, throwOnUserStats = true)

            val photoDetails = assertIs<ToolLookupResult.Found>(registry.findTool("get_photo_details"))
            val photoRes =
                assertIs<AgentResponse.ToolSuccess>(
                    photoDetails.handler.execute(buildJsonObject { put("photo_id", "p1") }),
                )
            assertTrue(assertIs<AgentContent.StructuredText>(photoRes.content[0]).text.contains("stats_error"))

            val photoResource = assertIs<ResourceLookupResult.Found>(registry.findResource("imagefeed://photo/p1"))
            val photoResourceRes = assertIs<AgentResponse.ResourceSuccess>(photoResource.handler.read("imagefeed://photo/p1"))
            assertTrue(assertIs<AgentResourceContent.TextResource>(photoResourceRes.contents[0]).text.contains("stats_error"))

            val userProfile = assertIs<ToolLookupResult.Found>(registry.findTool("get_user_profile"))
            val userRes =
                assertIs<AgentResponse.ToolSuccess>(
                    userProfile.handler.execute(
                        buildJsonObject {
                            put("username", "alice")
                            put("include_stats", true)
                        },
                    ),
                )
            assertTrue(assertIs<AgentContent.StructuredText>(userRes.content[0]).text.contains("stats_error"))

            val userResource = assertIs<ResourceLookupResult.Found>(registry.findResource("imagefeed://user/alice"))
            val userResourceRes = assertIs<AgentResponse.ResourceSuccess>(userResource.handler.read("imagefeed://user/alice"))
            assertTrue(assertIs<AgentResourceContent.TextResource>(userResourceRes.contents[0]).text.contains("stats_error"))
        }

    @Test
    fun `favorites storage exceptions map to LOCAL_STORAGE_ERROR`() =
        runTest {
            val registry = createRegistry(throwOnFavorites = true)

            val listFavs = assertIs<ToolLookupResult.Found>(registry.findTool("list_favorites"))
            val listFailure = assertIs<AgentResponse.ToolFailure>(listFavs.handler.execute(JsonObject(emptyMap())))
            assertEquals("LOCAL_STORAGE_ERROR", listFailure.errorCode)

            val getFav = assertIs<ToolLookupResult.Found>(registry.findTool("get_favorite"))
            val getFailure =
                assertIs<AgentResponse.ToolFailure>(
                    getFav.handler.execute(buildJsonObject { put("photo_id", "p1") }),
                )
            assertEquals("LOCAL_STORAGE_ERROR", getFailure.errorCode)
        }

    @Test
    fun `userSummaryJson includes portfolio_url and social and collections and topics include UTM`() =
        runTest {
            val registry = createRegistry()

            val userProfile = assertIs<ToolLookupResult.Found>(registry.findTool("get_user_profile"))
            val userRes =
                assertIs<AgentResponse.ToolSuccess>(
                    userProfile.handler.execute(buildJsonObject { put("username", "alice") }),
                )
            val userJson = assertIs<AgentContent.StructuredText>(userRes.content[0]).text
            assertTrue(userJson.contains("portfolio_url"))
            assertTrue(userJson.contains("alice.example.com"))
            assertTrue(userJson.contains("social"))
            assertTrue(userJson.contains("alice_ig"))

            val collectionDetails = assertIs<ToolLookupResult.Found>(registry.findTool("get_collection_details"))
            val colRes =
                assertIs<AgentResponse.ToolSuccess>(
                    collectionDetails.handler.execute(buildJsonObject { put("collection_id", "c1") }),
                )
            assertTrue(
                assertIs<AgentContent.StructuredText>(colRes.content[0]).text.contains(
                    "utm_source=ImageFeedApp&utm_medium=referral",
                ),
            )

            val searchCollections = assertIs<ToolLookupResult.Found>(registry.findTool("search_collections"))
            val searchColRes =
                assertIs<AgentResponse.ToolSuccess>(
                    searchCollections.handler.execute(buildJsonObject { put("query", "mountains") }),
                )
            assertTrue(
                assertIs<AgentContent.StructuredText>(searchColRes.content[0]).text.contains(
                    "utm_source=ImageFeedApp&utm_medium=referral",
                ),
            )

            val listTopics = assertIs<ToolLookupResult.Found>(registry.findTool("list_topics"))
            val topicsRes = assertIs<AgentResponse.ToolSuccess>(listTopics.handler.execute(JsonObject(emptyMap())))
            assertTrue(
                assertIs<AgentContent.StructuredText>(topicsRes.content[0]).text.contains(
                    "utm_source=ImageFeedApp&utm_medium=referral",
                ),
            )
        }
}
