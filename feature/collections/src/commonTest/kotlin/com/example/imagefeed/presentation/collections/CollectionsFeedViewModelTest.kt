package com.example.imagefeed.presentation.collections

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionLinks
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.ProfileImage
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

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionsFeedViewModelTest {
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

    private fun collection(id: String) =
        PhotoCollection(
            id = id,
            title = "Collection $id",
            totalPhotos = 10,
            user = user(),
            links = CollectionLinks("self", "html", "photos"),
        )

    @Test
    fun loadsInitialCollectionsSuccessfully() =
        runTest(testDispatcher) {
            val repository =
                FakeCollectionsRepository(
                    pages = mapOf(1 to listOf(collection("c-1"), collection("c-2"))),
                )
            val viewModel = CollectionsFeedViewModel(repository)
            advanceUntilIdle()

            val content = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(2, content.collections.size)
            assertFalse(content.isRefreshing)
            assertEquals(PaginationState.EndReached, content.pagination)
        }

    @Test
    fun handlesLoadingErrorGracefully() =
        runTest(testDispatcher) {
            val repository = FakeCollectionsRepository(shouldFail = true)
            val viewModel = CollectionsFeedViewModel(repository)
            advanceUntilIdle()

            val error = assertIs<CollectionsFeedState.Error>(viewModel.state.value)
            assertEquals(AppError.Network, error.error)
        }

    @Test
    fun refreshReloadsCollections() =
        runTest(testDispatcher) {
            val repository =
                FakeCollectionsRepository(
                    pages = mapOf(1 to listOf(collection("c-1"))),
                )
            val viewModel = CollectionsFeedViewModel(repository)
            advanceUntilIdle()

            val initial = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(1, initial.collections.size)

            repository.pages = mapOf(1 to listOf(collection("c-2"), collection("c-3")))
            viewModel.dispatch(CollectionsFeedIntent.Refresh)
            advanceUntilIdle()

            val refreshed = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(listOf("c-2", "c-3"), refreshed.collections.map { it.id })
            assertFalse(refreshed.isRefreshing)
        }

    @Test
    fun failedRefreshInContentClearsRefreshingWithoutDeadlockingLoadNextPage() =
        runTest(testDispatcher) {
            val page1 = (1..10).map { index -> collection("c-$index") }
            val page2 = listOf(collection("c-11"))
            val repository =
                FakeCollectionsRepository(
                    pages = mapOf(1 to page1, 2 to page2),
                )
            val viewModel = CollectionsFeedViewModel(repository)
            advanceUntilIdle()

            val initial = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(10, initial.collections.size)
            assertEquals(PaginationState.Idle, initial.pagination)

            repository.shouldFail = true
            viewModel.dispatch(CollectionsFeedIntent.Refresh)
            advanceUntilIdle()

            val afterFailedRefresh = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertFalse(afterFailedRefresh.isRefreshing)
            assertEquals(PaginationState.Idle, afterFailedRefresh.pagination)
            assertEquals(10, afterFailedRefresh.collections.size)

            repository.shouldFail = false
            viewModel.dispatch(CollectionsFeedIntent.LoadNextPage)
            advanceUntilIdle()

            val afterNextPage = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(11, afterNextPage.collections.size)
            assertEquals(2, afterNextPage.page)
            assertEquals(PaginationState.EndReached, afterNextPage.pagination)
        }

    @Test
    fun refreshFromErrorTransitionsToLoadingBeforeContent() =
        runTest(testDispatcher) {
            val repository = FakeCollectionsRepository(shouldFail = true)
            val viewModel = CollectionsFeedViewModel(repository)
            advanceUntilIdle()

            assertIs<CollectionsFeedState.Error>(viewModel.state.value)

            val gate = CompletableDeferred<List<PhotoCollection>>()
            repository.shouldFail = false
            repository.pendingPage1 = gate

            viewModel.dispatch(CollectionsFeedIntent.Refresh)
            runCurrent()

            assertIs<CollectionsFeedState.Loading>(viewModel.state.value)

            gate.complete(listOf(collection("c-1")))
            advanceUntilIdle()

            val content = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(listOf("c-1"), content.collections.map { it.id })
        }

    @Test
    fun refreshFromEmptyTransitionsToLoadingBeforeContent() =
        runTest(testDispatcher) {
            val repository = FakeCollectionsRepository(pages = mapOf(1 to emptyList()))
            val viewModel = CollectionsFeedViewModel(repository)
            advanceUntilIdle()

            assertIs<CollectionsFeedState.Empty>(viewModel.state.value)

            val gate = CompletableDeferred<List<PhotoCollection>>()
            repository.pendingPage1 = gate

            viewModel.dispatch(CollectionsFeedIntent.Refresh)
            runCurrent()

            assertIs<CollectionsFeedState.Loading>(viewModel.state.value)

            gate.complete(listOf(collection("c-1")))
            advanceUntilIdle()

            val content = assertIs<CollectionsFeedState.Content>(viewModel.state.value)
            assertEquals(listOf("c-1"), content.collections.map { it.id })
        }

    private class FakeCollectionsRepository(
        var pages: Map<Int, List<PhotoCollection>> = emptyMap(),
        var shouldFail: Boolean = false,
        var pendingPage1: CompletableDeferred<List<PhotoCollection>>? = null,
    ) : CollectionsRepository {
        override suspend fun getCollections(
            page: Int,
            perPage: Int,
        ): List<PhotoCollection> {
            if (page == 1) {
                val pending = pendingPage1
                if (pending != null) {
                    pendingPage1 = null
                    return pending.await()
                }
            }
            if (shouldFail) throw RuntimeException("Network error")
            return pages[page] ?: emptyList()
        }

        override suspend fun getCollection(id: String): PhotoCollection = error("Not used")

        override suspend fun getCollectionPhotos(
            id: String,
            page: Int,
            perPage: Int,
        ): List<Photo> = emptyList()

        override suspend fun getRelatedCollections(id: String): List<PhotoCollection> = emptyList()
    }
}
