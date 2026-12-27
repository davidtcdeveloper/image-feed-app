package com.example.imagefeed.presentation.profile

import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.HistoricalStats
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.StatMetric
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.model.UserStats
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
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserProfileViewModelTest {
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
            id = "user-alice",
            username = "alice",
            name = "Alice Test",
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
    fun loadsUserProfileAndDefaultPortfolioPhotos() =
        runTest(testDispatcher) {
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userPhotos = listOf(testPhoto("p-1"), testPhoto("p-2")),
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            assertIs<UserProfileState.Loading>(viewModel.state.value)

            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals("alice", content.user.username)
            assertEquals(ProfileTab.PORTFOLIO, content.activeTab)
            val portfolio = assertIs<ProfilePhotosTabState.Loaded>(content.portfolio)
            assertEquals(2, portfolio.photos.size)
            assertEquals(PaginationState.EndReached, portfolio.pagination)
        }

    @Test
    fun switchesToLikesTabAndLoadsLikes() =
        runTest(testDispatcher) {
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userLikes = listOf(testPhoto("p-liked")),
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.LIKES))
            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(ProfileTab.LIKES, content.activeTab)
            val likes = assertIs<ProfilePhotosTabState.Loaded>(content.likes)
            assertEquals(1, likes.photos.size)
        }

    @Test
    fun switchesToInsightsTabAndLoadsStats() =
        runTest(testDispatcher) {
            val stats =
                UserStats(
                    username = "alice",
                    downloads = StatMetric(500, HistoricalStats()),
                    views = StatMetric(1000, HistoricalStats()),
                )
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userStats = stats,
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.INSIGHTS))
            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(ProfileTab.INSIGHTS, content.activeTab)
            val insights = assertIs<ProfileInsightsState.Loaded>(content.insights)
            assertEquals(500, insights.stats.downloads.total)
        }

    @Test
    fun handlesErrorGracefully() =
        runTest(testDispatcher) {
            val repository = FakeProfileRepository(shouldFail = true)
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            val errorState = assertIs<UserProfileState.Error>(viewModel.state.value)
            assertEquals(AppError.Network, errorState.error)
        }

    @Test
    fun trackDownloadInvokesDownloadTracker() =
        runTest(testDispatcher) {
            val repository = FakeProfileRepository(user = testUser())
            val tracker = FakePhotoDownloadTracker()
            val viewModel = UserProfileViewModel("alice", repository, tracker)
            advanceUntilIdle()

            val photo = testPhoto("p-prof-dl")
            viewModel.dispatch(UserProfileIntent.TrackDownload(photo))
            advanceUntilIdle()

            assertTrue(tracker.downloadTracked)
            assertEquals("download-location-p-prof-dl", tracker.trackedUrl)
        }

    @Test
    fun switchesToCollectionsTabAndLoadsCollections() =
        runTest(testDispatcher) {
            val collection =
                PhotoCollection(
                    id = "col-1",
                    title = "Favorites",
                    totalPhotos = 3,
                    user = testUser(),
                )
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userCollections = listOf(collection),
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.COLLECTIONS))
            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(ProfileTab.COLLECTIONS, content.activeTab)
            val collections = assertIs<ProfileCollectionsTabState.Loaded>(content.collections)
            assertEquals(1, collections.collections.size)
            assertEquals("col-1", collections.collections.first().id)
        }

    @Test
    fun paginatesPortfolioPhotosAndReachesEnd() =
        runTest(testDispatcher) {
            val page1 = (1..15).map { testPhoto("p-$it") }
            val page2 = listOf(testPhoto("p-16"), testPhoto("p-17"))
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    photosByPage = mapOf(1 to page1, 2 to page2),
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            val initialContent = assertIs<UserProfileState.Content>(viewModel.state.value)
            val initialPortfolio = assertIs<ProfilePhotosTabState.Loaded>(initialContent.portfolio)
            assertEquals(15, initialPortfolio.photos.size)
            assertEquals(PaginationState.Idle, initialPortfolio.pagination)

            viewModel.dispatch(UserProfileIntent.LoadNextPage)
            advanceUntilIdle()

            val updatedContent = assertIs<UserProfileState.Content>(viewModel.state.value)
            val updatedPortfolio = assertIs<ProfilePhotosTabState.Loaded>(updatedContent.portfolio)
            assertEquals(17, updatedPortfolio.photos.size)
            assertEquals(2, updatedPortfolio.page)
            assertEquals(PaginationState.EndReached, updatedPortfolio.pagination)
        }

    @Test
    fun preservesCachedTabDataAndTrimsOutgoingTabToTwentyItems() =
        runTest(testDispatcher) {
            val page1 = (1..15).map { testPhoto("p-$it") }
            val page2 = (16..25).map { testPhoto("p-$it") }
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    photosByPage = mapOf(1 to page1, 2 to page2),
                    userLikes = listOf(testPhoto("liked-1")),
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.LoadNextPage)
            advanceUntilIdle()
            val expandedPortfolio =
                assertIs<ProfilePhotosTabState.Loaded>(
                    assertIs<UserProfileState.Content>(viewModel.state.value).portfolio,
                )
            assertEquals(25, expandedPortfolio.photos.size)

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.LIKES))
            advanceUntilIdle()

            val onLikesContent = assertIs<UserProfileState.Content>(viewModel.state.value)
            val trimmedPortfolio = assertIs<ProfilePhotosTabState.Loaded>(onLikesContent.portfolio)
            assertEquals(20, trimmedPortfolio.photos.size)
            assertEquals(1, trimmedPortfolio.page)
            assertEquals(PaginationState.Idle, trimmedPortfolio.pagination)
            assertEquals(1, assertIs<ProfilePhotosTabState.Loaded>(onLikesContent.likes).photos.size)

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.PORTFOLIO))
            advanceUntilIdle()
            val backToPortfolio = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(20, assertIs<ProfilePhotosTabState.Loaded>(backToPortfolio.portfolio).photos.size)
            assertEquals(1, assertIs<ProfilePhotosTabState.Loaded>(backToPortfolio.likes).photos.size)
        }

    @Test
    fun refreshReloadsProfileAndActiveTab() =
        runTest(testDispatcher) {
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userPhotos = listOf(testPhoto("p-1")),
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            repository.mutableUserPhotos = listOf(testPhoto("p-1"), testPhoto("p-new"))
            viewModel.dispatch(UserProfileIntent.Refresh)
            advanceUntilIdle()

            val refreshed = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(false, refreshed.isRefreshing)
            assertEquals(2, assertIs<ProfilePhotosTabState.Loaded>(refreshed.portfolio).photos.size)
        }

    @Test
    fun midLoadTabSwitchCancelsInFlightContentJobAndLoadsNewTab() =
        runTest(testDispatcher) {
            val likesGate = CompletableDeferred<Unit>()
            val collection = PhotoCollection(id = "col-1", title = "Nature", totalPhotos = 2, user = testUser())
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userLikes = listOf(testPhoto("liked-late")),
                    userCollections = listOf(collection),
                    likesGate = likesGate,
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.LIKES))
            runCurrent()
            assertIs<ProfilePhotosTabState.Loading>(
                assertIs<UserProfileState.Content>(viewModel.state.value).likes,
            )

            // Bug #6 regression: switching tabs mid-load cancels Likes job and loads Collections
            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.COLLECTIONS))
            advanceUntilIdle()
            likesGate.complete(Unit)
            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(ProfileTab.COLLECTIONS, content.activeTab)
            assertIs<ProfilePhotosTabState.Idle>(content.likes)
            assertEquals(1, assertIs<ProfileCollectionsTabState.Loaded>(content.collections).collections.size)
        }

    @Test
    fun refreshCancelsInFlightStatsJobAndReloadsActiveTab() =
        runTest(testDispatcher) {
            val statsGate = CompletableDeferred<Unit>()
            val freshStats = UserStats("alice", StatMetric(999, HistoricalStats()), StatMetric(2000, HistoricalStats()))
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userStats = freshStats,
                    statsGate = statsGate,
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.INSIGHTS))
            runCurrent()
            assertIs<ProfileInsightsState.Loading>(
                assertIs<UserProfileState.Content>(viewModel.state.value).insights,
            )

            // Bug #6 regression: refresh cancels in-flight statsJob so new reload is not deadlocked
            repository.statsGate = null
            viewModel.dispatch(UserProfileIntent.Refresh)
            advanceUntilIdle()
            statsGate.complete(Unit)
            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertEquals(ProfileTab.INSIGHTS, content.activeTab)
            assertEquals(false, content.isRefreshing)
            assertEquals(999, assertIs<ProfileInsightsState.Loaded>(content.insights).stats.downloads.total)
        }

    @Test
    fun perTabErrorIsIsolatedToFailedTab() =
        runTest(testDispatcher) {
            val repository =
                FakeProfileRepository(
                    user = testUser(),
                    userPhotos = listOf(testPhoto("p-1")),
                    failLikes = true,
                )
            val viewModel = UserProfileViewModel("alice", repository, FakePhotoDownloadTracker())
            advanceUntilIdle()

            viewModel.dispatch(UserProfileIntent.SelectTab(ProfileTab.LIKES))
            advanceUntilIdle()

            val content = assertIs<UserProfileState.Content>(viewModel.state.value)
            assertIs<ProfilePhotosTabState.Loaded>(content.portfolio)
            val likesError = assertIs<ProfilePhotosTabState.Error>(content.likes)
            assertEquals(AppError.Network, likesError.error)
        }

    private class FakeProfileRepository(
        private val user: User? = null,
        userPhotos: List<Photo> = emptyList(),
        private val photosByPage: Map<Int, List<Photo>> = emptyMap(),
        private val userLikes: List<Photo> = emptyList(),
        private val userCollections: List<PhotoCollection> = emptyList(),
        private val userStats: UserStats? = null,
        private val shouldFail: Boolean = false,
        private val failLikes: Boolean = false,
        var likesGate: CompletableDeferred<Unit>? = null,
        var statsGate: CompletableDeferred<Unit>? = null,
    ) : ProfileRepository {
        var mutableUserPhotos: List<Photo> = userPhotos

        override suspend fun getUserProfile(username: String): User {
            if (shouldFail) throw RuntimeException("User error")
            return user ?: error("No user")
        }

        override suspend fun getUserPhotos(
            username: String,
            page: Int,
            perPage: Int,
        ): List<Photo> = photosByPage[page] ?: if (page == 1) mutableUserPhotos else emptyList()

        override suspend fun getUserLikes(
            username: String,
            page: Int,
            perPage: Int,
        ): List<Photo> {
            likesGate?.await()
            if (failLikes) throw RuntimeException("Likes error")
            return userLikes
        }

        override suspend fun getUserCollections(
            username: String,
            page: Int,
            perPage: Int,
        ): List<PhotoCollection> = userCollections

        override suspend fun getUserStats(username: String): UserStats {
            statsGate?.await()
            return userStats ?: error("No stats")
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
