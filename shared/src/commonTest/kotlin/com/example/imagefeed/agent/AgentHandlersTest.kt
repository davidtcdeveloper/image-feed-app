package com.example.imagefeed.agent

import com.example.imagefeed.collections.data.CollectionsRepository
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
import com.example.imagefeed.model.StatMetric
import com.example.imagefeed.model.Topic
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.model.UserStats
import com.example.imagefeed.search.data.SearchRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AgentHandlersTest {
    private val sampleUser =
        User(
            id = "u1",
            username = "alice",
            name = "Alice Smith",
            profileImage = ProfileImage("s", "m", "l"),
            links = UserLinks("self", "https://unsplash.com/@alice", "photos"),
        )

    private val samplePhoto =
        Photo(
            id = "p1",
            width = 1000,
            height = 800,
            urls =
                PhotoUrls(
                    raw = "https://images.unsplash.com/photo-p1?ixid=XYZ99",
                    full = "https://images.unsplash.com/photo-p1?ixid=XYZ99",
                    regular = "https://images.unsplash.com/photo-p1?ixid=XYZ99",
                    small = "https://images.unsplash.com/photo-p1?ixid=XYZ99",
                    thumb = "https://images.unsplash.com/photo-p1?ixid=XYZ99",
                ),
            user = sampleUser,
            links =
                PhotoLinks(
                    selfLink = "https://api.unsplash.com/photos/p1",
                    html = "https://unsplash.com/photos/p1",
                    download = "https://unsplash.com/photos/p1/download",
                    downloadLocation = "https://api.unsplash.com/photos/p1/download",
                ),
        )

    private val sampleTopic = Topic(id = "t1", slug = "nature", title = "Nature", totalPhotos = 42)
    private val sampleCollection =
        PhotoCollection(id = "c1", title = "Mountains", totalPhotos = 12, user = sampleUser)

    private fun createRegistry(
        throwOnDetails: Throwable? = null,
        favoriteById: Photo? = samplePhoto,
        imageStatus: HttpStatusCode = HttpStatusCode.OK,
    ): AgentCapabilityRegistry {
        val favorites =
            object : FavoritesRepository {
                override fun observeIsFavorite(photoId: String) = kotlinx.coroutines.flow.flowOf(false)

                override fun observeFavoritePhotos() = kotlinx.coroutines.flow.flowOf(listOf(samplePhoto))

                override suspend fun getFavoriteById(photoId: String): Photo? = if (favoriteById?.id == photoId) favoriteById else null

                override suspend fun isFavorite(photoId: String): Boolean = false

                override suspend fun toggleFavorite(photo: Photo): Boolean = false

                override suspend fun removeFavorite(photoId: String) = Unit
            }
        val mockEngine =
            MockEngine {
                respond(
                    content = byteArrayOf(10, 20, 30),
                    status = imageStatus,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                )
            }
        val pipeline = ImageFetchPipeline(cdnClientProvider = { HttpClient(mockEngine) })

        return AgentHandlers.buildRegistry(
            feedRepository = {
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
            searchRepository = {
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
            photoDetailsRepository = {
                object : PhotoDetailsRepository {
                    override suspend fun getPhotoDetails(
                        id: String,
                        forceRefresh: Boolean,
                    ): Photo {
                        throwOnDetails?.let { throw it }
                        return samplePhoto
                    }

                    override suspend fun getPhotoStats(
                        id: String,
                        forceRefresh: Boolean,
                    ) = PhotoStats(id = id, downloads = StatMetric(100), views = StatMetric(5000))
                }
            },
            collectionsRepository = {
                object : CollectionsRepository {
                    override suspend fun getCollections(
                        page: Int,
                        perPage: Int,
                    ) = listOf(sampleCollection)

                    override suspend fun getCollection(id: String) = sampleCollection

                    override suspend fun getCollectionPhotos(
                        id: String,
                        page: Int,
                        perPage: Int,
                    ) = listOf(samplePhoto)

                    override suspend fun getRelatedCollections(id: String) = listOf(sampleCollection)
                }
            },
            profileRepository = {
                object : ProfileRepository {
                    override suspend fun getUserProfile(username: String) = sampleUser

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

                    override suspend fun getUserStats(username: String) =
                        UserStats(username = username, downloads = StatMetric(200), views = StatMetric(9000))
                }
            },
            favoritesRepository = { favorites },
            imageFetchPipeline = { pipeline },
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
                assertTrue(it.annotations.idempotentHint)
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
                    assertIs<AgentResourceContent.BlobResource>(success.contents.first())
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
}
