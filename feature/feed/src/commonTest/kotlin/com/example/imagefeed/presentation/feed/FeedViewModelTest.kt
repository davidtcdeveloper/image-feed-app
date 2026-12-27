package com.example.imagefeed.presentation.feed

import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.Topic
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.presentation.mvi.PaginationState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun user() =
        User(
            id = "user-1",
            username = "user-1",
            name = "User One",
            profileImage = ProfileImage("small", "medium", "large"),
            links = UserLinks("self", "html", "photos"),
        )

    private fun photo(id: String) =
        Photo(
            id = id,
            width = 100,
            height = 100,
            urls = PhotoUrls("raw", "full", "regular", "small", "thumb"),
            user = user(),
            links = PhotoLinks("self", "html", "download", "download-location-$id"),
        )

    @Test
    fun loadsInitialFeedAndTopics() =
        runTest(testDispatcher) {
            val repository =
                FakeFeedRepository(
                    topics = listOf(Topic("t1", "nature", "Nature", totalPhotos = 2)),
                    photosByPage = mapOf("editorial" to mapOf(1 to listOf(photo("p1"), photo("p2")))),
                )
            val tracker = FakePhotoDownloadTracker()

            val viewModel = FeedViewModel(repository, tracker)
            advanceUntilIdle()

            val topics = assertIs<TopicsState.Loaded>(viewModel.state.value.topics)
            assertEquals(listOf("Nature"), topics.topics.map { it.title })
            assertEquals("editorial", viewModel.state.value.selectedTopicSlug)

            val feed = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(2, feed.photos.size)
            assertTrue(feed.photos.any { it.id == "p1" })
        }

    @Test
    fun selectingTopicLoadsTopicSpecificPhotos() =
        runTest(testDispatcher) {
            val repository =
                FakeFeedRepository(
                    topics = listOf(Topic("t1", "nature", "Nature", totalPhotos = 2)),
                    photosByPage =
                        mapOf(
                            "editorial" to mapOf(1 to listOf(photo("editorial-1"))),
                            "nature" to mapOf(1 to listOf(photo("nature-1"))),
                        ),
                )
            val tracker = FakePhotoDownloadTracker()

            val viewModel = FeedViewModel(repository, tracker)
            advanceUntilIdle()

            viewModel.dispatch(FeedIntent.SelectTopic("nature"))
            advanceUntilIdle()

            assertEquals("nature", viewModel.state.value.selectedTopicSlug)
            val feed = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(listOf("nature-1"), feed.photos.map { it.id })
        }

    @Test
    fun refreshReplacesFeedContent() =
        runTest(testDispatcher) {
            val repository =
                FakeFeedRepository(
                    topics = emptyList(),
                    photosByPage = mapOf("editorial" to mapOf(1 to listOf(photo("old-1")))),
                    refreshedPhotosByPage = mapOf("editorial" to mapOf(1 to listOf(photo("fresh-1"), photo("fresh-2")))),
                )
            val tracker = FakePhotoDownloadTracker()

            val viewModel = FeedViewModel(repository, tracker)
            advanceUntilIdle()

            viewModel.dispatch(FeedIntent.Refresh)
            advanceUntilIdle()

            val feed = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(listOf("fresh-1", "fresh-2"), feed.photos.map { it.id })
            assertEquals(1, feed.page)
            assertFalse(feed.isRefreshing)
        }

    @Test
    fun trackDownloadInvokesDownloadTracker() =
        runTest(testDispatcher) {
            val repository = FakeFeedRepository()
            val tracker = FakePhotoDownloadTracker()
            val viewModel = FeedViewModel(repository, tracker)
            advanceUntilIdle()

            val testPhoto = photo("p-track")
            viewModel.dispatch(FeedIntent.TrackDownload(testPhoto))
            advanceUntilIdle()

            assertTrue(tracker.downloadTracked)
            assertEquals("download-location-p-track", tracker.trackedUrl)
        }

    @Test
    fun switchingTopicMidRefreshCancelsRefreshAndLoadsNewTopicWithoutDeadlock() =
        runTest(testDispatcher) {
            val naturePage1 = (1..15).map { index -> photo("nature-$index") }
            val naturePage2 = listOf(photo("nature-16"))
            val repository =
                FakeFeedRepository(
                    topics = listOf(Topic("t1", "nature", "Nature", totalPhotos = 16)),
                    photosByPage =
                        mapOf(
                            "editorial" to mapOf(1 to listOf(photo("editorial-1"))),
                            "nature" to mapOf(1 to naturePage1, 2 to naturePage2),
                        ),
                )
            val viewModel = FeedViewModel(repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            val refreshGate = CompletableDeferred<List<Photo>>()
            repository.pendingPhotos["editorial"] = refreshGate

            viewModel.dispatch(FeedIntent.Refresh)
            runCurrent()

            val refreshing = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertTrue(refreshing.isRefreshing)

            viewModel.dispatch(FeedIntent.SelectTopic("nature"))
            advanceUntilIdle()

            assertEquals("nature", viewModel.state.value.selectedTopicSlug)
            val natureFeed = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertFalse(natureFeed.isRefreshing)
            assertEquals(15, natureFeed.photos.size)
            assertEquals(PaginationState.Idle, natureFeed.pagination)

            viewModel.dispatch(FeedIntent.LoadNextPage)
            advanceUntilIdle()

            val paginated = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(16, paginated.photos.size)
            assertEquals(2, paginated.page)
            assertEquals(PaginationState.EndReached, paginated.pagination)
        }

    @Test
    fun failedRefreshDoesNotDeadlockSubsequentLoadNextPage() =
        runTest(testDispatcher) {
            val page1 = (1..15).map { index -> photo("editorial-$index") }
            val page2 = listOf(photo("editorial-16"))
            val repository =
                FakeFeedRepository(
                    photosByPage = mapOf("editorial" to mapOf(1 to page1, 2 to page2)),
                )
            val viewModel = FeedViewModel(repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            val initial = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(15, initial.photos.size)
            assertEquals(PaginationState.Idle, initial.pagination)

            repository.shouldFailPhotos = true
            viewModel.dispatch(FeedIntent.Refresh)
            advanceUntilIdle()

            val afterFailedRefresh = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertFalse(afterFailedRefresh.isRefreshing)
            assertEquals(PaginationState.Idle, afterFailedRefresh.pagination)
            assertEquals(15, afterFailedRefresh.photos.size)

            repository.shouldFailPhotos = false
            viewModel.dispatch(FeedIntent.LoadNextPage)
            advanceUntilIdle()

            val afterNextPage = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(16, afterNextPage.photos.size)
            assertEquals(2, afterNextPage.page)
            assertEquals(PaginationState.EndReached, afterNextPage.pagination)
        }

    @Test
    fun topicsErrorStaysIsolatedAlongsideHealthyFeedContent() =
        runTest(testDispatcher) {
            val repository =
                FakeFeedRepository(
                    shouldFailTopics = true,
                    photosByPage = mapOf("editorial" to mapOf(1 to listOf(photo("p1")))),
                )
            val viewModel = FeedViewModel(repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            val topicsError = assertIs<TopicsState.Error>(viewModel.state.value.topics)
            assertEquals(AppError.Network, topicsError.error)

            val feed = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(listOf("p1"), feed.photos.map { it.id })
        }

    @Test
    fun refreshFromFeedErrorTransitionsToLoadingBeforeContent() =
        runTest(testDispatcher) {
            val repository = FakeFeedRepository(shouldFailPhotos = true)
            val viewModel = FeedViewModel(repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            assertIs<FeedContentState.Error>(viewModel.state.value.feed)

            val gate = CompletableDeferred<List<Photo>>()
            repository.shouldFailPhotos = false
            repository.pendingPhotos["editorial"] = gate

            viewModel.dispatch(FeedIntent.Refresh)
            runCurrent()

            assertIs<FeedContentState.Loading>(viewModel.state.value.feed)

            gate.complete(listOf(photo("recovered-1")))
            advanceUntilIdle()

            val content = assertIs<FeedContentState.Content>(viewModel.state.value.feed)
            assertEquals(listOf("recovered-1"), content.photos.map { it.id })
        }

    private class FakeFeedRepository(
        private val topics: List<Topic> = emptyList(),
        private val photosByPage: Map<String, Map<Int, List<Photo>>> = emptyMap(),
        private val refreshedPhotosByPage: Map<String, Map<Int, List<Photo>>> = emptyMap(),
        var shouldFailTopics: Boolean = false,
        var shouldFailPhotos: Boolean = false,
        val pendingPhotos: MutableMap<String, CompletableDeferred<List<Photo>>> = mutableMapOf(),
    ) : FeedRepository {
        private var isRefreshed = false

        override suspend fun getPhotos(
            page: Int,
            perPage: Int,
        ): List<Photo> {
            pendingPhotos.remove("editorial")?.let { return it.await() }
            if (shouldFailPhotos) throw RuntimeException("Network error")
            val active = if (isRefreshed && refreshedPhotosByPage.containsKey("editorial")) refreshedPhotosByPage else photosByPage
            isRefreshed = true
            return active["editorial"]?.get(page) ?: emptyList()
        }

        override suspend fun getRandomPhotos(
            orientation: String?,
            query: String?,
            count: Int?,
        ): List<Photo> = emptyList()

        override suspend fun getTopics(
            page: Int,
            perPage: Int,
        ): List<Topic> {
            if (shouldFailTopics) throw RuntimeException("Topics error")
            return topics
        }

        override suspend fun getTopicPhotos(
            idOrSlug: String,
            page: Int,
            perPage: Int,
        ): List<Photo> {
            pendingPhotos.remove(idOrSlug)?.let { return it.await() }
            if (shouldFailPhotos) throw RuntimeException("Network error")
            val active = if (isRefreshed && refreshedPhotosByPage.containsKey(idOrSlug)) refreshedPhotosByPage else photosByPage
            isRefreshed = true
            return active[idOrSlug]?.get(page) ?: emptyList()
        }
    }

    private class FakePhotoDownloadTracker : PhotoDownloadTracker {
        var downloadTracked = false
        var trackedUrl: String? = null

        override suspend fun trackDownload(downloadLocationUrl: String) {
            downloadTracked = true
            trackedUrl = downloadLocationUrl
        }
    }
}
