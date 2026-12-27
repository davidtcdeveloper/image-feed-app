package com.example.imagefeed.presentation.search

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.search.data.SearchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UnifiedSearchViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun user(id: String) =
        User(
            id = "user-$id",
            username = "user-$id",
            name = "User $id",
            profileImage = ProfileImage("small", "medium", "large"),
            links = UserLinks("self", "html", "photos"),
        )

    private fun photo(id: String) =
        Photo(
            id = id,
            width = 100,
            height = 100,
            urls = PhotoUrls("raw", "full", "regular", "small", "thumb"),
            user = user("u1"),
            links = PhotoLinks("self", "html", "download", "download-location-$id"),
        )

    @Test
    fun debouncesQueryAndExecutesSearch() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p-search-1")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.UpdateQuery("nature"))
            advanceTimeBy(100)
            assertIs<PhotoSearchTabState.Idle>(viewModel.state.value.photos)

            advanceTimeBy(250)
            advanceUntilIdle()

            val photosTab = assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
            assertEquals(1, photosTab.photos.size)
            assertEquals("p-search-1", photosTab.photos[0].id)
        }

    @Test
    fun blankQueryClearsResults() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p-search-1")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("nature"))
            advanceUntilIdle()
            assertEquals(1, assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos).photos.size)

            viewModel.dispatch(UnifiedSearchIntent.UpdateQuery(""))
            advanceUntilIdle()
            assertIs<PhotoSearchTabState.Idle>(viewModel.state.value.photos)
            assertEquals("", viewModel.state.value.query)
        }

    @Test
    fun managesSearchHistory() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository()
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.AddHistoryEntry("mountains"))
            advanceUntilIdle()
            assertEquals(
                "mountains",
                viewModel.state.value.searchHistory
                    .first(),
            )

            viewModel.dispatch(UnifiedSearchIntent.RemoveHistoryEntry("mountains"))
            advanceUntilIdle()
            assertTrue(
                viewModel.state.value.searchHistory
                    .none { it == "mountains" },
            )

            viewModel.dispatch(UnifiedSearchIntent.ClearHistory)
            advanceUntilIdle()
            assertTrue(
                viewModel.state.value.searchHistory
                    .isEmpty(),
            )
        }

    @Test
    fun submitSearchDismissesSearchAndPerformsImmediateSearch() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p-immediate")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SetSearchActive(true))
            advanceUntilIdle()
            assertTrue(viewModel.state.value.isSearchActive)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("cars"))
            advanceUntilIdle()

            assertEquals(false, viewModel.state.value.isSearchActive)
            val photosTab = assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
            assertEquals(1, photosTab.photos.size)
            assertEquals(
                "cars",
                viewModel.state.value.searchHistory
                    .first(),
            )
        }

    @Test
    fun selectColorUpdatesFilterAndTogglesOffCleanly() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository()
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.TEAL))
            advanceUntilIdle()
            assertEquals(SearchColorFilter.TEAL, viewModel.state.value.filters.color)

            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.ANY))
            advanceUntilIdle()
            assertEquals(SearchColorFilter.ANY, viewModel.state.value.filters.color)
        }

    @Test
    fun selectColorAppliesFilterToActiveSearchAtRepositoryBoundary() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p-colored")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("nature"))
            advanceUntilIdle()
            assertNull(repository.lastColor)

            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.GREEN))
            advanceUntilIdle()
            assertEquals(SearchColorFilter.GREEN, viewModel.state.value.filters.color)
            assertEquals("green", repository.lastColor)

            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.ANY))
            advanceUntilIdle()
            assertEquals(SearchColorFilter.ANY, viewModel.state.value.filters.color)
            assertNull(repository.lastColor)
        }

    @Test
    fun selectColorSwitchesToPhotosTabWhenNonPhotoTabActive() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository()
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(SearchTab.COLLECTIONS))
            advanceUntilIdle()
            assertEquals(SearchTab.COLLECTIONS, viewModel.state.value.activeTab)

            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.RED))
            advanceUntilIdle()
            assertEquals(SearchTab.PHOTOS, viewModel.state.value.activeTab)
            assertEquals(SearchColorFilter.RED, viewModel.state.value.filters.color)
        }

    @Test
    fun rapidColorSelectionCancelsPriorSearchJobAndAppliesLatest() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p1")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("nature"))
            advanceUntilIdle()

            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.TEAL))
            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.ORANGE))
            viewModel.dispatch(UnifiedSearchIntent.SelectColor(SearchColorFilter.BLUE))
            advanceUntilIdle()

            assertEquals(SearchColorFilter.BLUE, viewModel.state.value.filters.color)
            assertEquals("blue", repository.lastColor)
        }

    @Test
    fun searchFailureEmitsPerTabErrorWithoutAffectingOtherTabs() =
        runTest(testDispatcher) {
            val repository =
                FakeSearchRepository(
                    photoResults = listOf(photo("p-ok")),
                    failCollections = true,
                )
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("nature"))
            advanceUntilIdle()
            assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)

            viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(SearchTab.COLLECTIONS))
            advanceUntilIdle()

            val colError = assertIs<CollectionSearchTabState.Error>(viewModel.state.value.collections)
            assertEquals(AppError.Network, colError.error)
            assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
        }

    @Test
    fun searchesCollectionsAndUsersTabs() =
        runTest(testDispatcher) {
            val collection =
                CollectionSummary(
                    id = "col-1",
                    title = "Mountains",
                    totalPhotos = 10,
                    user = user("u1"),
                )
            val foundUser = user("found")
            val repository =
                FakeSearchRepository(
                    collectionResults = listOf(collection),
                    userResults = listOf(foundUser),
                )
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("mountain"))
            advanceUntilIdle()

            viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(SearchTab.COLLECTIONS))
            advanceUntilIdle()
            assertEquals(SearchTab.COLLECTIONS, viewModel.state.value.activeTab)
            assertEquals(1, assertIs<CollectionSearchTabState.Content>(viewModel.state.value.collections).collections.size)

            viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(SearchTab.USERS))
            advanceUntilIdle()
            assertEquals(SearchTab.USERS, viewModel.state.value.activeTab)
            assertEquals(1, assertIs<UserSearchTabState.Content>(viewModel.state.value.users).users.size)
        }

    @Test
    fun paginatesPhotosAndReachesEnd() =
        runTest(testDispatcher) {
            val page1 = (1..15).map { photo("p-$it") }
            val page2 = listOf(photo("p-16"))
            val repository =
                FakeSearchRepository(
                    photosByPage = mapOf(1 to page1, 2 to page2),
                    totalPhotoPages = 2,
                )
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("nature"))
            advanceUntilIdle()
            val page1State = assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
            assertEquals(15, page1State.photos.size)
            assertEquals(PaginationState.Idle, page1State.pagination)

            viewModel.dispatch(UnifiedSearchIntent.LoadNextPage)
            advanceUntilIdle()
            val page2State = assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
            assertEquals(16, page2State.photos.size)
            assertEquals(2, page2State.page)
            assertEquals(PaginationState.EndReached, page2State.pagination)
        }

    @Test
    fun setTabTrimsOutgoingTabToTwentyItemsWithoutWipingOtherTabs() =
        runTest(testDispatcher) {
            val page1 = (1..15).map { photo("p-$it") }
            val page2 = (16..25).map { photo("p-$it") }
            val collection = CollectionSummary(id = "col-1", title = "Nature", totalPhotos = 5, user = user("u1"))
            val repository =
                FakeSearchRepository(
                    photosByPage = mapOf(1 to page1, 2 to page2),
                    totalPhotoPages = 2,
                    collectionResults = listOf(collection),
                )
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("nature"))
            advanceUntilIdle()
            viewModel.dispatch(UnifiedSearchIntent.LoadNextPage)
            advanceUntilIdle()
            assertEquals(25, assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos).photos.size)

            // Bug #5 regression: switching tabs trims outgoing tab to 20 without wiping other tabs
            viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(SearchTab.COLLECTIONS))
            advanceUntilIdle()

            val retainedPhotos = assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
            assertEquals(20, retainedPhotos.photos.size)
            assertEquals(1, retainedPhotos.page)
            assertEquals(PaginationState.Idle, retainedPhotos.pagination)
            assertEquals(1, assertIs<CollectionSearchTabState.Content>(viewModel.state.value.collections).collections.size)

            // Switching back to PHOTOS preserves both tabs
            viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(SearchTab.PHOTOS))
            advanceUntilIdle()
            assertEquals(20, assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos).photos.size)
            assertEquals(1, assertIs<CollectionSearchTabState.Content>(viewModel.state.value.collections).collections.size)
        }

    @Test
    fun applyFiltersAndSelectOrientationUpdatesFiltersAndReSearches() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p-1")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("ocean"))
            advanceUntilIdle()

            viewModel.dispatch(UnifiedSearchIntent.SelectOrientation(SearchOrientationFilter.PORTRAIT))
            advanceUntilIdle()
            assertEquals(SearchOrientationFilter.PORTRAIT, viewModel.state.value.filters.orientation)
            assertEquals("portrait", repository.lastOrientation)

            viewModel.dispatch(
                UnifiedSearchIntent.ApplyFilters(
                    SearchFilters(
                        orderBy = SearchOrderBy.LATEST,
                        color = SearchColorFilter.BLUE,
                        orientation = SearchOrientationFilter.LANDSCAPE,
                    ),
                ),
            )
            advanceUntilIdle()
            assertEquals(SearchOrderBy.LATEST, viewModel.state.value.filters.orderBy)
            assertEquals("latest", repository.lastOrderBy)
            assertEquals("blue", repository.lastColor)
            assertEquals("landscape", repository.lastOrientation)
        }

    @Test
    fun refreshReloadsActiveTab() =
        runTest(testDispatcher) {
            val repository = FakeSearchRepository(photoResults = listOf(photo("p-1")))
            val viewModel = UnifiedSearchViewModel(repository)

            viewModel.dispatch(UnifiedSearchIntent.SubmitSearch("sky"))
            advanceUntilIdle()
            assertEquals(1, assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos).photos.size)

            repository.mutablePhotoResults = listOf(photo("p-1"), photo("p-2"))
            viewModel.dispatch(UnifiedSearchIntent.Refresh)
            advanceUntilIdle()

            val refreshed = assertIs<PhotoSearchTabState.Content>(viewModel.state.value.photos)
            assertEquals(false, refreshed.isRefreshing)
            assertEquals(2, refreshed.photos.size)
        }

    private class FakeSearchRepository(
        photoResults: List<Photo> = emptyList(),
        private val photosByPage: Map<Int, List<Photo>> = emptyMap(),
        private val totalPhotoPages: Int = 1,
        private val collectionResults: List<CollectionSummary> = emptyList(),
        private val userResults: List<User> = emptyList(),
        private val shouldFail: Boolean = false,
        private val failCollections: Boolean = false,
    ) : SearchRepository {
        var mutablePhotoResults: List<Photo> = photoResults
        var lastOrderBy: String? = null
        var lastColor: String? = null
        var lastOrientation: String? = null

        override suspend fun searchPhotos(
            query: String,
            page: Int,
            perPage: Int,
            orderBy: String?,
            color: String?,
            orientation: String?,
            contentFilter: String?,
        ): SearchResponse<Photo> {
            if (shouldFail) throw RuntimeException("Network failure")
            lastOrderBy = orderBy
            lastColor = color
            lastOrientation = orientation
            val results = photosByPage[page] ?: if (page == 1) mutablePhotoResults else emptyList()
            return SearchResponse(
                total = results.size,
                totalPages = totalPhotoPages,
                results = results,
            )
        }

        override suspend fun searchCollections(
            query: String,
            page: Int,
            perPage: Int,
        ): SearchResponse<CollectionSummary> {
            if (failCollections) throw RuntimeException("Collections failure")
            return SearchResponse(
                total = collectionResults.size,
                totalPages = 1,
                results = collectionResults,
            )
        }

        override suspend fun searchUsers(
            query: String,
            page: Int,
            perPage: Int,
        ): SearchResponse<User> =
            SearchResponse(
                total = userResults.size,
                totalPages = 1,
                results = userResults,
            )
    }
}
