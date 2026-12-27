package com.example.imagefeed.presentation.collection

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.core.network.filterDistinctAgainst
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.presentation.mvi.MviViewModel
import com.example.imagefeed.presentation.mvi.PaginationState
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@AssistedInject
class CollectionDetailViewModel(
    @Assisted private val collectionId: String,
    private val repository: CollectionsRepository,
    private val downloadTracker: PhotoDownloadTracker,
) : MviViewModel<CollectionDetailState, CollectionDetailIntent, CollectionDetailEffect>(CollectionDetailState()) {
    @AssistedFactory
    interface Factory {
        fun create(collectionId: String): CollectionDetailViewModel
    }

    private var headerJob: Job? = null
    private var photosJob: Job? = null
    private var refreshJob: Job? = null

    init {
        dispatch(CollectionDetailIntent.LoadCollection)
        dispatch(CollectionDetailIntent.LoadNextPage)
    }

    override fun dispatch(intent: CollectionDetailIntent) {
        when (intent) {
            is CollectionDetailIntent.LoadCollection -> loadHeaderAndRelated()
            is CollectionDetailIntent.LoadNextPage -> loadNextPhotosPage()
            is CollectionDetailIntent.Refresh -> refresh()
            is CollectionDetailIntent.TrackDownload -> trackDownload(intent.photo)
        }
    }

    private fun loadHeaderAndRelated() {
        headerJob?.cancel()
        updateState { it.copy(header = CollectionHeaderState.Loading) }
        headerJob =
            viewModelScope.launch {
                val collectionDetails =
                    try {
                        repository.getCollection(collectionId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val appError = e.toAppError()
                        updateState { it.copy(header = CollectionHeaderState.Error(appError)) }
                        sendEffect(CollectionDetailEffect.ShowError(appError))
                        return@launch
                    }

                updateState {
                    it.copy(
                        header =
                            CollectionHeaderState.Loaded(
                                collection = collectionDetails,
                                isLoadingRelated = true,
                            ),
                    )
                }

                try {
                    val relatedCollections =
                        repository
                            .getRelatedCollections(collectionId)
                            .distinctBy { col -> col.id }
                    updateState { current ->
                        current.withLoadedHeader { loaded ->
                            loaded.copy(related = relatedCollections, isLoadingRelated = false)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    updateState { current ->
                        current.withLoadedHeader { loaded -> loaded.copy(isLoadingRelated = false) }
                    }
                }
            }
    }

    private fun loadNextPhotosPage() {
        when (val currentPhotos = state.value.photos) {
            CollectionPhotosState.Loading -> {
                if (photosJob?.isActive != true) {
                    loadInitialPhotos()
                }
            }
            is CollectionPhotosState.Content -> {
                if (currentPhotos.pagination == PaginationState.Idle && !state.value.isRefreshing) {
                    loadIncrementalPhotosPage(currentPhotos)
                }
            }
            CollectionPhotosState.Empty, is CollectionPhotosState.Error -> Unit
        }
    }

    private fun loadInitialPhotos() {
        photosJob?.cancel()
        updateState { it.copy(photos = CollectionPhotosState.Loading) }
        photosJob =
            viewModelScope.launch {
                try {
                    val fresh = repository.getCollectionPhotos(collectionId, page = 1, perPage = PAGE_SIZE)
                    val distinct = fresh.distinctBy { photo -> photo.id }
                    val nextPhotos =
                        if (distinct.isEmpty()) {
                            CollectionPhotosState.Empty
                        } else {
                            CollectionPhotosState.Content(
                                photos = distinct,
                                page = 1,
                                pagination =
                                    if (fresh.size < PAGE_SIZE) {
                                        PaginationState.EndReached
                                    } else {
                                        PaginationState.Idle
                                    },
                            )
                        }
                    updateState { it.copy(photos = nextPhotos) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { it.copy(photos = CollectionPhotosState.Error(appError)) }
                    sendEffect(CollectionDetailEffect.ShowError(appError))
                }
            }
    }

    private fun loadIncrementalPhotosPage(current: CollectionPhotosState.Content) {
        updateState { state ->
            state.withContentPhotos { content ->
                content.copy(pagination = PaginationState.Loading)
            }
        }
        val nextPage = current.page + 1

        photosJob =
            viewModelScope.launch {
                try {
                    val newPhotos =
                        repository.getCollectionPhotos(
                            collectionId,
                            page = nextPage,
                            perPage = PAGE_SIZE,
                        )
                    updateState { state ->
                        state.withContentPhotos { content ->
                            val uniqueNew = newPhotos.filterDistinctAgainst(content.photos) { photo -> photo.id }
                            val endReached =
                                newPhotos.size < PAGE_SIZE ||
                                    (newPhotos.isNotEmpty() && uniqueNew.isEmpty())
                            content.copy(
                                photos = content.photos + uniqueNew,
                                page = nextPage,
                                pagination =
                                    if (endReached) {
                                        PaginationState.EndReached
                                    } else {
                                        PaginationState.Idle
                                    },
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { state ->
                        state.withContentPhotos { content ->
                            content.copy(pagination = PaginationState.Idle)
                        }
                    }
                    sendEffect(CollectionDetailEffect.ShowError(appError))
                }
            }
    }

    private fun refresh() {
        refreshJob?.cancel()
        headerJob?.cancel()
        photosJob?.cancel()
        updateState {
            it.copy(
                header = CollectionHeaderState.Loading,
                photos = CollectionPhotosState.Loading,
                isRefreshing = true,
            )
        }
        loadHeaderAndRelated()
        loadInitialPhotos()
        refreshJob =
            viewModelScope.launch {
                headerJob?.join()
                photosJob?.join()
                updateState { it.copy(isRefreshing = false) }
            }
    }

    private fun trackDownload(photo: Photo) {
        viewModelScope.launch {
            downloadTracker.trackDownload(photo.links.downloadLocation)
        }
    }

    override fun teardown() {
        super.teardown()
        refreshJob?.cancel()
        headerJob?.cancel()
        photosJob?.cancel()
    }

    private inline fun CollectionDetailState.withLoadedHeader(
        transform: (CollectionHeaderState.Loaded) -> CollectionHeaderState.Loaded,
    ): CollectionDetailState {
        val loaded = header as? CollectionHeaderState.Loaded ?: return this
        return copy(header = transform(loaded))
    }

    private inline fun CollectionDetailState.withContentPhotos(
        transform: (CollectionPhotosState.Content) -> CollectionPhotosState.Content,
    ): CollectionDetailState {
        val content = photos as? CollectionPhotosState.Content ?: return this
        return copy(photos = transform(content))
    }

    private companion object {
        const val PAGE_SIZE = 15
    }
}
