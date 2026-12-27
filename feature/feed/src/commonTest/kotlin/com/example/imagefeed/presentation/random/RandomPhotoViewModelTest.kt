package com.example.imagefeed.presentation.random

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class RandomPhotoViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testUser() =
        User(
            id = "user-1",
            username = "user-1",
            name = "User One",
            profileImage = ProfileImage("small", "medium", "large"),
            links = UserLinks("self", "html", "photos"),
        )

    private fun testPhoto(id: String) =
        Photo(
            id = id,
            width = 100,
            height = 100,
            urls = PhotoUrls("raw", "full", "regular", "small", "thumb"),
            user = testUser(),
            links = PhotoLinks("self", "html", "download", "download-location-$id"),
        )

    @Test
    fun fetchesRandomPhotoSuccessfully() =
        runTest(testDispatcher) {
            val photo = testPhoto("random-1")
            val repository = FakeFeedRepository(randomPhotos = listOf(photo))
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker)
            advanceUntilIdle()

            val state = assertIs<RandomPhotoState.Loaded>(viewModel.state.value)
            assertEquals("random-1", state.photo.id)
            viewModel.clear()
        }

    @Test
    fun handlesFetchFailureGracefully() =
        runTest(testDispatcher) {
            val repository = FakeFeedRepository(shouldFail = true)
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker)
            advanceUntilIdle()

            val state = assertIs<RandomPhotoState.Error>(viewModel.state.value)
            assertEquals(AppError.Network, state.error)
            viewModel.clear()
        }

    @Test
    fun trackDownloadInvokesDownloadTracker() =
        runTest(testDispatcher) {
            val photo = testPhoto("random-1")
            val repository = FakeFeedRepository(randomPhotos = listOf(photo))
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker)
            advanceUntilIdle()

            viewModel.dispatch(RandomPhotoIntent.TrackDownload)
            advanceUntilIdle()

            assertTrue(tracker.downloadTracked)
            assertEquals("download-location-random-1", tracker.trackedUrl)
            viewModel.clear()
        }

    @Test
    fun doesNotAutoFetchWhenAutoFetchOnInitIsFalseAndFetchesOnExplicitIntent() =
        runTest(testDispatcher) {
            val photo = testPhoto("random-manual-1")
            val repository = FakeFeedRepository(randomPhotos = listOf(photo))
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker, autoFetchOnInit = false)

            advanceUntilIdle()

            assertEquals(0, repository.randomCallCount)
            assertIs<RandomPhotoState.Idle>(viewModel.state.value)

            viewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
            advanceUntilIdle()

            assertEquals(1, repository.randomCallCount)
            val state = assertIs<RandomPhotoState.Loaded>(viewModel.state.value)
            assertEquals("random-manual-1", state.photo.id)
            viewModel.clear()
        }

    @Test
    fun emptyResponseTransitionsDirectlyToNotFoundErrorWithoutTornIdle() =
        runTest(testDispatcher) {
            val repository = FakeFeedRepository(randomPhotos = emptyList())
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker, autoFetchOnInit = false)

            val states = mutableListOf<RandomPhotoState>()
            val collectJob =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    viewModel.state.collect { states.add(it) }
                }

            viewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
            advanceUntilIdle()
            collectJob.cancel()

            assertEquals(
                listOf(
                    RandomPhotoState.Idle,
                    RandomPhotoState.Loading,
                    RandomPhotoState.Error(AppError.NotFound),
                ),
                states,
            )
            assertEquals(RandomPhotoEffect.FetchFailed(AppError.NotFound), viewModel.effects.first())
            viewModel.clear()
        }

    @Test
    fun subsequentFailureAfterLoadedDropsStalePhotoAndSkipsTrackDownload() =
        runTest(testDispatcher) {
            val photo = testPhoto("random-1")
            val repository = FakeFeedRepository(randomPhotos = listOf(photo))
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker)
            advanceUntilIdle()

            assertIs<RandomPhotoState.Loaded>(viewModel.state.value)

            repository.shouldFail = true
            val states = mutableListOf<RandomPhotoState>()
            val collectJob =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    viewModel.state.collect { states.add(it) }
                }

            viewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
            advanceUntilIdle()
            collectJob.cancel()

            assertEquals(
                listOf(
                    RandomPhotoState.Loaded(photo),
                    RandomPhotoState.Loading,
                    RandomPhotoState.Error(AppError.Network),
                ),
                states,
            )

            viewModel.dispatch(RandomPhotoIntent.TrackDownload)
            advanceUntilIdle()

            assertFalse(tracker.downloadTracked)
            viewModel.clear()
        }

    @Test
    fun reentrantFetchWhileLoadingIsIgnored() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            val photo = testPhoto("random-1")
            val repository = FakeFeedRepository(randomPhotos = listOf(photo), fetchGate = gate)
            val tracker = FakePhotoDownloadTracker()
            val viewModel = RandomPhotoViewModel(repository, tracker, autoFetchOnInit = false)

            viewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
            runCurrent()

            assertIs<RandomPhotoState.Loading>(viewModel.state.value)
            assertEquals(1, repository.randomCallCount)

            viewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
            runCurrent()

            assertIs<RandomPhotoState.Loading>(viewModel.state.value)
            assertEquals(1, repository.randomCallCount)

            gate.complete(Unit)
            advanceUntilIdle()

            val state = assertIs<RandomPhotoState.Loaded>(viewModel.state.value)
            assertEquals("random-1", state.photo.id)
            assertEquals(1, repository.randomCallCount)
            viewModel.clear()
        }

    private class FakeFeedRepository(
        var randomPhotos: List<Photo> = emptyList(),
        var shouldFail: Boolean = false,
        private val fetchGate: CompletableDeferred<Unit>? = null,
    ) : FeedRepository {
        var randomCallCount: Int = 0

        override suspend fun getPhotos(
            page: Int,
            perPage: Int,
        ): List<Photo> = emptyList()

        override suspend fun getRandomPhotos(
            orientation: String?,
            query: String?,
            count: Int?,
        ): List<Photo> {
            randomCallCount++
            fetchGate?.await()
            if (shouldFail) throw RuntimeException("Random failure")
            return randomPhotos
        }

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

    private class FakePhotoDownloadTracker : PhotoDownloadTracker {
        var downloadTracked = false
        var trackedUrl: String? = null

        override suspend fun trackDownload(downloadLocationUrl: String) {
            downloadTracked = true
            trackedUrl = downloadLocationUrl
        }
    }
}
