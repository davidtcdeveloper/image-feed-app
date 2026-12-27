package com.example.imagefeed.presentation.collections

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.network.filterDistinctAgainst
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.presentation.mvi.MviViewModel
import com.example.imagefeed.presentation.mvi.PaginationState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Inject
class CollectionsFeedViewModel(
    private val repository: CollectionsRepository,
) : MviViewModel<CollectionsFeedState, CollectionsFeedIntent, CollectionsFeedEffect>(CollectionsFeedState.Loading) {
    private var pageJob: Job? = null
    private var refreshJob: Job? = null

    init {
        dispatch(CollectionsFeedIntent.LoadInitial)
    }

    override fun dispatch(intent: CollectionsFeedIntent) {
        when (intent) {
            is CollectionsFeedIntent.LoadInitial -> loadInitial(emitScrollToTop = false)
            is CollectionsFeedIntent.LoadNextPage -> loadNextPage()
            is CollectionsFeedIntent.Refresh -> refresh()
        }
    }

    private fun loadInitial(emitScrollToTop: Boolean) {
        pageJob?.cancel()
        refreshJob?.cancel()
        updateState { CollectionsFeedState.Loading }

        pageJob =
            viewModelScope.launch {
                try {
                    val fresh = repository.getCollections(page = 1, perPage = PAGE_SIZE)
                    val nextState = buildInitialState(fresh)
                    updateState { nextState }
                    if (emitScrollToTop && nextState is CollectionsFeedState.Content) {
                        sendEffect(CollectionsFeedEffect.ScrollToTop)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { CollectionsFeedState.Error(appError) }
                    sendEffect(CollectionsFeedEffect.ShowError(appError))
                }
            }
    }

    private fun refresh() {
        when (val current = state.value) {
            is CollectionsFeedState.Content -> refreshContent(current)
            is CollectionsFeedState.Error, CollectionsFeedState.Empty -> loadInitial(emitScrollToTop = true)
            CollectionsFeedState.Loading -> {
                if (pageJob?.isActive != true && refreshJob?.isActive != true) {
                    loadInitial(emitScrollToTop = true)
                }
            }
        }
    }

    private fun refreshContent(current: CollectionsFeedState.Content) {
        if (current.isRefreshing) return

        pageJob?.cancel()
        updateStateIf<CollectionsFeedState.Content> { content ->
            content.copy(
                isRefreshing = true,
                pagination =
                    if (content.pagination == PaginationState.Loading) {
                        PaginationState.Idle
                    } else {
                        content.pagination
                    },
            )
        }

        refreshJob =
            viewModelScope.launch {
                try {
                    val fresh = repository.getCollections(page = 1, perPage = PAGE_SIZE)
                    val nextState = buildInitialState(fresh)
                    updateState { nextState }
                    if (nextState is CollectionsFeedState.Content) {
                        sendEffect(CollectionsFeedEffect.ScrollToTop)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateStateIf<CollectionsFeedState.Content> { content ->
                        content.copy(isRefreshing = false)
                    }
                    sendEffect(CollectionsFeedEffect.ShowError(appError))
                }
            }
    }

    private fun loadNextPage() {
        when (val current = state.value) {
            CollectionsFeedState.Loading -> {
                if (pageJob?.isActive != true && refreshJob?.isActive != true) {
                    loadInitial(emitScrollToTop = false)
                }
            }
            is CollectionsFeedState.Content -> loadNextContentPage(current)
            CollectionsFeedState.Empty, is CollectionsFeedState.Error -> Unit
        }
    }

    private fun loadNextContentPage(current: CollectionsFeedState.Content) {
        if (current.isRefreshing || current.pagination != PaginationState.Idle) return

        updateStateIf<CollectionsFeedState.Content> { content ->
            content.copy(pagination = PaginationState.Loading)
        }
        val nextPage = current.page + 1

        pageJob =
            viewModelScope.launch {
                try {
                    val newCollections = repository.getCollections(page = nextPage, perPage = PAGE_SIZE)
                    updateStateIf<CollectionsFeedState.Content> { content ->
                        val uniqueNew = newCollections.filterDistinctAgainst(content.collections) { col -> col.id }
                        val endReached =
                            newCollections.size < PAGE_SIZE ||
                                (newCollections.isNotEmpty() && uniqueNew.isEmpty())
                        content.copy(
                            collections = content.collections + uniqueNew,
                            page = nextPage,
                            pagination = if (endReached) PaginationState.EndReached else PaginationState.Idle,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateStateIf<CollectionsFeedState.Content> { content ->
                        content.copy(pagination = PaginationState.Idle)
                    }
                    sendEffect(CollectionsFeedEffect.ShowError(appError))
                }
            }
    }

    private fun buildInitialState(fresh: List<PhotoCollection>): CollectionsFeedState {
        val distinct = fresh.distinctBy { col -> col.id }
        return if (distinct.isEmpty()) {
            CollectionsFeedState.Empty
        } else {
            CollectionsFeedState.Content(
                collections = distinct,
                page = 1,
                isRefreshing = false,
                pagination = if (fresh.size < PAGE_SIZE) PaginationState.EndReached else PaginationState.Idle,
            )
        }
    }

    override fun teardown() {
        super.teardown()
        pageJob?.cancel()
        refreshJob?.cancel()
    }

    private companion object {
        const val PAGE_SIZE = 10
    }
}
