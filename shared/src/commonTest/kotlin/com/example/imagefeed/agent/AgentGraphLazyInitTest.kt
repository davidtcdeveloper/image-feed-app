package com.example.imagefeed.agent

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.agent.contract.ToolLookupResult
import com.example.imagefeed.core.agent.mcp.FrameTransport
import com.example.imagefeed.core.agent.mcp.McpProtocolAdapter
import com.example.imagefeed.core.database.FavoritesRepository
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.model.StatMetric
import com.example.imagefeed.model.Topic
import com.example.imagefeed.model.User
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.model.UserStats
import com.example.imagefeed.search.data.SearchRepository
import dev.zacsweers.metro.createGraph
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AgentGraphLazyInitTest {
    @Test
    fun `AgentGraph Tier 0 handshake instantiates zero repositories or HttpClient`() =
        runTest {
            val graph = createGraph<AgentGraph>()
            val inbound = Channel<String>(Channel.UNLIMITED)
            val outbound = mutableListOf<String>()
            inbound.trySend("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""")
            val transport =
                object : FrameTransport {
                    override fun receiveFrames(): Flow<String> = inbound.receiveAsFlow()

                    override suspend fun sendFrame(line: String) {
                        outbound += line
                        when (outbound.size) {
                            1 -> {
                                inbound.send("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
                                inbound.send("""{"jsonrpc":"2.0","id":3,"method":"resources/list"}""")
                                inbound.send("""{"jsonrpc":"2.0","id":4,"method":"resources/templates/list"}""")
                            }
                            4 -> inbound.close()
                        }
                    }
                }

            val adapter =
                McpProtocolAdapter(
                    transport = transport,
                    registry = graph.registry,
                    backpressureController = graph.backpressureController,
                )
            adapter.run()

            assertEquals(4, outbound.size)
            assertEquals(17, graph.registry.listTools().size)
            assertEquals(2, graph.registry.listResources().size)
            assertEquals(4, graph.registry.listResourceTemplates().size)
            assertTrue(outbound.any { it.contains("get_editorial_feed") })
            assertTrue(outbound.any { it.contains("imagefeed://favorites") })

            val pipeline = graph.imageFetchPipelineProvider()
            assertFalse(pipeline.isCdnClientInitialized)
            pipeline.close()
        }

    @Test
    fun `Tier 0 Tier 1 and Tier 2 providers remain strictly isolated`() =
        runTest {
            var feedInitCount = 0
            var searchInitCount = 0
            var detailsInitCount = 0
            var collectionsInitCount = 0
            var profileInitCount = 0
            var favoritesInitCount = 0
            var pipelineInitCount = 0
            var cdnClientInitCount = 0

            val pipeline =
                AgentModule.provideImageFetchPipeline(
                    cdnClientProvider = {
                        cdnClientInitCount++
                        HttpClient(MockEngine { error("unused") })
                    },
                )
            assertEquals(0, cdnClientInitCount)
            assertFalse(pipeline.isCdnClientInitialized)

            val upstream =
                AgentModule.provideAgentUpstreamRepos(
                    feed = {
                        feedInitCount++
                        StubFeedRepository
                    },
                    search = {
                        searchInitCount++
                        StubSearchRepository
                    },
                    details = {
                        detailsInitCount++
                        StubPhotoDetailsRepository
                    },
                    collections = {
                        collectionsInitCount++
                        StubCollectionsRepository
                    },
                    profile = {
                        profileInitCount++
                        StubProfileRepository
                    },
                )
            val coordinator = AgentModule.provideAgentConcurrencyCoordinator()
            val deps =
                AgentModule.provideAgentHandlerDeps(
                    upstream = upstream,
                    favorites = {
                        favoritesInitCount++
                        StubFavoritesRepository
                    },
                    imageFetchPipeline = {
                        pipelineInitCount++
                        pipeline
                    },
                    concurrencyCoordinator = coordinator,
                )
            val registry = AgentModule.provideAgentCapabilityRegistry(deps)

            // Tier 0: list tools & resources
            assertEquals(17, registry.listTools().size)
            assertEquals(2, registry.listResources().size)
            assertEquals(4, registry.listResourceTemplates().size)
            assertEquals(
                0,
                feedInitCount + searchInitCount + detailsInitCount + collectionsInitCount + profileInitCount + favoritesInitCount +
                    pipelineInitCount + cdnClientInitCount,
            )

            // Tier 2: Favorites tool never initializes Unsplash repos or HttpClient
            val listFavs = assertIs<ToolLookupResult.Found>(registry.findTool("list_favorites"))
            listFavs.handler.execute(JsonObject(emptyMap()))
            assertEquals(1, favoritesInitCount)
            assertEquals(
                0,
                feedInitCount + searchInitCount + detailsInitCount + collectionsInitCount + profileInitCount + pipelineInitCount +
                    cdnClientInitCount,
            )

            // Tier 1: Feed tool never initializes FavoritesRepository again
            val listTopics = assertIs<ToolLookupResult.Found>(registry.findTool("list_topics"))
            listTopics.handler.execute(JsonObject(emptyMap()))
            assertEquals(1, feedInitCount)
            assertEquals(1, favoritesInitCount)
            assertEquals(0, pipelineInitCount)
            assertEquals(0, cdnClientInitCount)
            pipeline.close()
        }

    @Test
    fun `McpServerBridge run can be invoked multiple times cleanly`() =
        runTest {
            repeat(2) {
                val outbound = mutableListOf<String>()
                var step = 0
                val transport =
                    object : McpTransportBridge() {
                        override fun readNextFrame(): McpInboundFrame {
                            step++
                            return when (step) {
                                1 ->
                                    McpInboundFrame.Line(
                                        """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""",
                                    )
                                2 -> McpInboundFrame.Line("""{"jsonrpc":"2.0","id":2,"method":"ping"}""")
                                else -> McpInboundFrame.EndOfStream
                            }
                        }

                        override fun writeFrame(line: String): Boolean {
                            outbound += line
                            return true
                        }
                    }

                val exitCode = McpServerBridge.run(transport)
                assertEquals(0, exitCode)
                assertEquals(2, outbound.size)
            }
        }
}

private object StubFeedRepository : FeedRepository {
    override suspend fun getPhotos(
        page: Int,
        perPage: Int,
    ): List<Photo> = emptyList()

    override suspend fun getRandomPhotos(
        orientation: String?,
        query: String?,
        count: Int?,
    ): List<Photo> = emptyList()

    override suspend fun getTopics(
        page: Int,
        perPage: Int,
    ): List<Topic> = emptyList()

    override suspend fun getTopicPhotos(
        idOrSlug: String,
        page: Int,
        perPage: Int,
    ): List<Photo> = emptyList()
}

private object StubSearchRepository : SearchRepository {
    override suspend fun searchPhotos(
        query: String,
        page: Int,
        perPage: Int,
        orderBy: String?,
        color: String?,
        orientation: String?,
        contentFilter: String?,
    ): SearchResponse<Photo> = SearchResponse(0, 0, emptyList())

    override suspend fun searchCollections(
        query: String,
        page: Int,
        perPage: Int,
    ): SearchResponse<CollectionSummary> = SearchResponse(0, 0, emptyList())

    override suspend fun searchUsers(
        query: String,
        page: Int,
        perPage: Int,
    ): SearchResponse<User> = SearchResponse(0, 0, emptyList())
}

private object StubPhotoDetailsRepository : PhotoDetailsRepository {
    override suspend fun getPhotoDetails(
        id: String,
        forceRefresh: Boolean,
    ): Photo = error("unused")

    override suspend fun getPhotoStats(
        id: String,
        forceRefresh: Boolean,
    ): PhotoStats = PhotoStats(id = id, downloads = StatMetric(0), views = StatMetric(0))
}

private object StubCollectionsRepository : CollectionsRepository {
    override suspend fun getCollections(
        page: Int,
        perPage: Int,
    ): List<PhotoCollection> = emptyList()

    override suspend fun getCollection(id: String): PhotoCollection = error("unused")

    override suspend fun getCollectionPhotos(
        id: String,
        page: Int,
        perPage: Int,
    ): List<Photo> = emptyList()

    override suspend fun getRelatedCollections(id: String): List<PhotoCollection> = emptyList()
}

private object StubProfileRepository : ProfileRepository {
    override suspend fun getUserProfile(username: String): User = error("unused")

    override suspend fun getUserPhotos(
        username: String,
        page: Int,
        perPage: Int,
    ): List<Photo> = emptyList()

    override suspend fun getUserLikes(
        username: String,
        page: Int,
        perPage: Int,
    ): List<Photo> = emptyList()

    override suspend fun getUserCollections(
        username: String,
        page: Int,
        perPage: Int,
    ): List<PhotoCollection> = emptyList()

    override suspend fun getUserStats(username: String): UserStats =
        UserStats(username = username, downloads = StatMetric(0), views = StatMetric(0))
}

private object StubFavoritesRepository : FavoritesRepository {
    override fun observeIsFavorite(photoId: String): Flow<Boolean> = flowOf(false)

    override fun observeFavoritePhotos(): Flow<List<Photo>> = flowOf(emptyList())

    override suspend fun getFavoriteById(photoId: String): Photo? = null

    override suspend fun isFavorite(photoId: String): Boolean = false

    override suspend fun toggleFavorite(photo: Photo): Boolean = false

    override suspend fun removeFavorite(photoId: String) = Unit
}
