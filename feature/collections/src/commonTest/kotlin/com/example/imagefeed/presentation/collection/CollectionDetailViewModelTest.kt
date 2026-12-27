package com.example.imagefeed.presentation.collection

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionLinks
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.presentation.mvi.PaginationState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class CollectionDetailViewModelTest {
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

    private fun collection(
        id: String = "col-1",
        title: String = "Test Collection",
    ) = PhotoCollection(
        id = id,
        title = title,
        totalPhotos = 10,
        user = user(),
        links = CollectionLinks("self", "html", "photos"),
    )

    @Test
    fun loadsCollectionHeaderPhotosAndRelatedSuccessfully() =
        runTest(testDispatcher) {
            val testCollection = collection()
            val testPhotos = listOf(photo("p-col-1"), photo("p-col-2"))
            val testRelated = listOf(collection(id = "col-related-1", title = "Related Collection"))

            val repository =
                FakeCollectionsRepository(
                    collection = testCollection,
                    photosByPage = mutableMapOf(1 to testPhotos),
                    related = testRelated,
                )
            val tracker = FakePhotoDownloadTracker()

            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            val header = assertIs<CollectionHeaderState.Loaded>(viewModel.state.value.header)
            assertEquals("Test Collection", header.collection.title)
            assertEquals(1, header.related.size)
            assertEquals("Related Collection", header.related[0].title)
            assertFalse(header.isLoadingRelated)

            val photos = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(2, photos.photos.size)
            assertEquals(1, photos.page)
            assertEquals(PaginationState.EndReached, photos.pagination)
            viewModel.clear()
        }

    @Test
    fun handlesErrorGracefully() =
        runTest(testDispatcher) {
            val repository = FakeCollectionsRepository(shouldFailHeader = true, shouldFailPhotos = true)
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-fail", repository, tracker)
            advanceUntilIdle()

            val headerError = assertIs<CollectionHeaderState.Error>(viewModel.state.value.header)
            assertEquals(AppError.Network, headerError.error)
            val photosError = assertIs<CollectionPhotosState.Error>(viewModel.state.value.photos)
            assertEquals(AppError.Network, photosError.error)
            viewModel.clear()
        }

    @Test
    fun trackDownloadInvokesDownloadTracker() =
        runTest(testDispatcher) {
            val repository = FakeCollectionsRepository()
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            val testPhoto = photo("p-download")
            viewModel.dispatch(CollectionDetailIntent.TrackDownload(testPhoto))
            advanceUntilIdle()

            assertTrue(tracker.downloadTracked)
            assertEquals("download-location-p-download", tracker.trackedUrl)
            viewModel.clear()
        }

    @Test
    fun refreshReloadsCollection() =
        runTest(testDispatcher) {
            val repository =
                FakeCollectionsRepository(
                    collection = collection(),
                    photosByPage = mutableMapOf(1 to listOf(photo("p-1"))),
                )
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            val initialPhotos = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(1, initialPhotos.photos.size)

            viewModel.dispatch(CollectionDetailIntent.Refresh)
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isRefreshing)
            val refreshedPhotos = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(1, refreshedPhotos.photos.size)
            viewModel.clear()
        }

    @Test
    fun refreshCancelsInFlightPhotosJobAndClearsIsRefreshingAfterBothComplete() =
        runTest(testDispatcher) {
            val page1Photos = (1..15).map { photo("p-1-$it") }
            val stalePage2Photos = listOf(photo("p-2-stale"))
            val freshPage1Photos = listOf(photo("p-fresh-1"))

            val repository =
                FakeCollectionsRepository(
                    collection = collection(),
                    photosByPage =
                        mutableMapOf(
                            1 to page1Photos,
                            2 to stalePage2Photos,
                        ),
                )
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            repository.photosDelayMs = 500L
            viewModel.dispatch(CollectionDetailIntent.LoadNextPage)
            testScheduler.advanceTimeBy(100L)
            testScheduler.runCurrent()

            val loadingMore = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(PaginationState.Loading, loadingMore.pagination)

            repository.photosByPage[1] = freshPage1Photos
            repository.photosDelayMs = 200L
            repository.headerDelayMs = 300L
            viewModel.dispatch(CollectionDetailIntent.Refresh)
            testScheduler.runCurrent()

            assertTrue(viewModel.state.value.isRefreshing)
            assertIs<CollectionHeaderState.Loading>(viewModel.state.value.header)
            assertIs<CollectionPhotosState.Loading>(viewModel.state.value.photos)

            advanceUntilIdle()

            assertFalse(viewModel.state.value.isRefreshing)
            val refreshedPhotos = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(listOf("p-fresh-1"), refreshedPhotos.photos.map { it.id })
            assertEquals(1, refreshedPhotos.page)
            viewModel.clear()
        }

    @Test
    fun headerFailureSkipsRelatedCollectionsWhilePhotosRemainContent() =
        runTest(testDispatcher) {
            val repository =
                FakeCollectionsRepository(
                    collection = collection(),
                    photosByPage = mutableMapOf(1 to listOf(photo("p-1"), photo("p-2"))),
                    shouldFailHeader = true,
                )
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            val headerError = assertIs<CollectionHeaderState.Error>(viewModel.state.value.header)
            assertEquals(AppError.Network, headerError.error)
            assertEquals(0, repository.relatedCalls)

            val photosContent = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(listOf("p-1", "p-2"), photosContent.photos.map { it.id })
            viewModel.clear()
        }

    @Test
    fun loadCollectionRetriesHeaderWithoutWipingLoadedPhotos() =
        runTest(testDispatcher) {
            val repository =
                FakeCollectionsRepository(
                    collection = collection(title = "Recovered Collection"),
                    photosByPage = mutableMapOf(1 to listOf(photo("p-keep-1"))),
                    shouldFailHeader = true,
                )
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            assertIs<CollectionHeaderState.Error>(viewModel.state.value.header)
            val photosBeforeRetry = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(listOf("p-keep-1"), photosBeforeRetry.photos.map { it.id })
            assertEquals(1, repository.photosCalls)

            repository.shouldFailHeader = false
            viewModel.dispatch(CollectionDetailIntent.LoadCollection)
            advanceUntilIdle()

            val header = assertIs<CollectionHeaderState.Loaded>(viewModel.state.value.header)
            assertEquals("Recovered Collection", header.collection.title)
            val photosAfterRetry = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(photosBeforeRetry, photosAfterRetry)
            assertEquals(1, repository.photosCalls)
            viewModel.clear()
        }

    @Test
    fun paginationTransitionsThroughLoadingAndEndReached() =
        runTest(testDispatcher) {
            val page1 = (1..15).map { photo("p-$it") }
            val page2 = (16..18).map { photo("p-$it") }
            val repository =
                FakeCollectionsRepository(
                    collection = collection(),
                    photosByPage = mutableMapOf(1 to page1, 2 to page2),
                )
            val tracker = FakePhotoDownloadTracker()
            val viewModel = CollectionDetailViewModel("col-1", repository, tracker)
            advanceUntilIdle()

            val afterPage1 = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(15, afterPage1.photos.size)
            assertEquals(1, afterPage1.page)
            assertEquals(PaginationState.Idle, afterPage1.pagination)

            viewModel.dispatch(CollectionDetailIntent.LoadNextPage)
            advanceUntilIdle()

            val afterPage2 = assertIs<CollectionPhotosState.Content>(viewModel.state.value.photos)
            assertEquals(18, afterPage2.photos.size)
            assertEquals(2, afterPage2.page)
            assertEquals(PaginationState.EndReached, afterPage2.pagination)
            viewModel.clear()
        }

    private class FakeCollectionsRepository(
        private val collection: PhotoCollection? = null,
        val photosByPage: MutableMap<Int, List<Photo>> = mutableMapOf(),
        private val related: List<PhotoCollection> = emptyList(),
        var shouldFailHeader: Boolean = false,
        var shouldFailPhotos: Boolean = false,
    ) : CollectionsRepository {
        var headerDelayMs: Long = 0L
        var photosDelayMs: Long = 0L
        var relatedCalls: Int = 0
        var photosCalls: Int = 0

        override suspend fun getCollections(
            page: Int,
            perPage: Int,
        ): List<PhotoCollection> = emptyList()

        override suspend fun getCollection(id: String): PhotoCollection {
            if (headerDelayMs > 0L) delay(headerDelayMs)
            if (shouldFailHeader) throw RuntimeException("Collection failure")
            return collection ?: error("No collection")
        }

        override suspend fun getCollectionPhotos(
            id: String,
            page: Int,
            perPage: Int,
        ): List<Photo> {
            photosCalls++
            if (photosDelayMs > 0L) delay(photosDelayMs)
            if (shouldFailPhotos) throw RuntimeException("Photos failure")
            return photosByPage[page].orEmpty()
        }

        override suspend fun getRelatedCollections(id: String): List<PhotoCollection> {
            relatedCalls++
            if (shouldFailHeader) throw RuntimeException("Related failure")
            return related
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
