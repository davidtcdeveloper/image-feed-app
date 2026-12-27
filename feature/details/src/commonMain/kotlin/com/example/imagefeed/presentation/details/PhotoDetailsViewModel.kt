package com.example.imagefeed.presentation.details

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.core.database.FavoritesRepository
import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.cache.NavigationPreviewCache
import com.example.imagefeed.presentation.mvi.MviViewModel
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@AssistedInject
class PhotoDetailsViewModel(
    @Assisted private val photoId: String,
    private val repository: PhotoDetailsRepository,
    private val downloadTracker: PhotoDownloadTracker,
    private val favoritesRepository: FavoritesRepository,
    previewCache: NavigationPreviewCache = NavigationPreviewCache(),
) : MviViewModel<PhotoDetailsState, PhotoDetailsIntent, PhotoDetailsEffect>(
        PhotoDetailsState(content = initialContent(photoId, previewCache)),
    ) {
    @AssistedFactory
    interface Factory {
        fun create(photoId: String): PhotoDetailsViewModel
    }

    private var loadJob: Job? = null
    private var favoriteObserveJob: Job? = null

    init {
        observeFavoriteStatus()
        dispatch(PhotoDetailsIntent.LoadDetails)
    }

    override fun dispatch(intent: PhotoDetailsIntent) {
        when (intent) {
            is PhotoDetailsIntent.LoadDetails -> loadDetails(forceRefresh = false)
            is PhotoDetailsIntent.Retry -> loadDetails(forceRefresh = true)
            is PhotoDetailsIntent.TrackDownload -> trackDownload(intent.photo)
            is PhotoDetailsIntent.ToggleFavorite -> toggleFavorite(intent.fallbackPhoto)
        }
    }

    private fun observeFavoriteStatus() {
        favoriteObserveJob?.cancel()
        favoriteObserveJob =
            viewModelScope.launch {
                favoritesRepository
                    .observeIsFavorite(photoId)
                    .catch { e -> sendEffect(PhotoDetailsEffect.ShowErrorSnackbar(e.toAppError())) }
                    .collect { isFavorite ->
                        updateState { it.copy(isFavorite = isFavorite) }
                    }
            }
    }

    private fun loadDetails(forceRefresh: Boolean = false) {
        loadJob?.cancel()
        updateState { current ->
            current.copy(content = toLoadingContent(current.content, forceRefresh))
        }
        loadJob =
            viewModelScope.launch {
                seedOfflineFallbackIfNeeded()
                coroutineScope {
                    val detailsDeferred = async { fetchAndApplyDetails(forceRefresh) }
                    val statsDeferred = async { fetchStatsResult(forceRefresh) }
                    detailsDeferred.await()
                    val statsState = statsDeferred.await()
                    applyStatsState(statsState)
                }
            }
    }

    private suspend fun seedOfflineFallbackIfNeeded() {
        if (state.value.content is PhotoDetailsContent.Ready) return
        val cachedPhoto =
            try {
                favoritesRepository.getFavoriteById(photoId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: return

        updateState { current ->
            if (current.content is PhotoDetailsContent.Ready) {
                current
            } else {
                current.copy(
                    content =
                        PhotoDetailsContent.Ready(
                            photo = cachedPhoto,
                            detailsSync = DetailsSyncState.Loading,
                            stats = PhotoStatsState.Loading,
                        ),
                )
            }
        }
    }

    private suspend fun fetchAndApplyDetails(forceRefresh: Boolean) {
        try {
            val loadedDetails =
                repository.getPhotoDetails(
                    id = photoId,
                    forceRefresh = forceRefresh,
                )
            updateState { current ->
                val existingStats =
                    (current.content as? PhotoDetailsContent.Ready)?.stats ?: PhotoStatsState.Loading
                current.copy(
                    content =
                        PhotoDetailsContent.Ready(
                            photo = loadedDetails,
                            detailsSync = DetailsSyncState.Idle,
                            stats = existingStats,
                        ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val appError = e.toAppError()
            updateState { current ->
                val nextContent =
                    when (val content = current.content) {
                        is PhotoDetailsContent.Ready ->
                            content.copy(detailsSync = DetailsSyncState.Failed(appError))
                        PhotoDetailsContent.Loading, is PhotoDetailsContent.Error ->
                            PhotoDetailsContent.Error(appError)
                    }
                current.copy(content = nextContent)
            }
            sendEffect(PhotoDetailsEffect.ShowErrorSnackbar(appError))
        }
    }

    private suspend fun fetchStatsResult(forceRefresh: Boolean): PhotoStatsState =
        try {
            val stats =
                repository.getPhotoStats(
                    id = photoId,
                    forceRefresh = forceRefresh,
                )
            PhotoStatsState.Loaded(stats)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PhotoStatsState.Failed(e.toAppError())
        }

    private fun applyStatsState(statsState: PhotoStatsState) {
        var appliedToReady = false
        updateState { current ->
            val ready = current.content as? PhotoDetailsContent.Ready ?: return@updateState current
            appliedToReady = true
            current.copy(content = ready.copy(stats = statsState))
        }
        if (appliedToReady && statsState is PhotoStatsState.Failed) {
            sendEffect(PhotoDetailsEffect.ShowErrorSnackbar(statsState.error))
        }
    }

    private fun toggleFavorite(fallbackPhoto: Photo?) {
        val targetPhoto = (state.value.content as? PhotoDetailsContent.Ready)?.photo ?: fallbackPhoto
        if (targetPhoto == null && !state.value.isFavorite) return

        viewModelScope.launch {
            try {
                val isFavorite =
                    if (targetPhoto != null) {
                        favoritesRepository.toggleFavorite(targetPhoto)
                    } else {
                        favoritesRepository.removeFavorite(photoId)
                        false
                    }
                updateState { it.copy(isFavorite = isFavorite) }
                sendEffect(PhotoDetailsEffect.ShowFavoriteToggledSnackbar(isFavorite))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendEffect(PhotoDetailsEffect.ShowErrorSnackbar(e.toAppError()))
            }
        }
    }

    private fun trackDownload(photo: Photo) {
        viewModelScope.launch {
            downloadTracker.trackDownload(photo.links.downloadLocation)
        }
    }

    override fun teardown() {
        super.teardown()
        loadJob?.cancel()
        favoriteObserveJob?.cancel()
    }

    private companion object {
        fun initialContent(
            photoId: String,
            previewCache: NavigationPreviewCache,
        ): PhotoDetailsContent {
            val previewPhoto = previewCache.getPhoto(photoId)
            return if (previewPhoto != null) {
                PhotoDetailsContent.Ready(
                    photo = previewPhoto,
                    detailsSync = DetailsSyncState.Loading,
                    stats = PhotoStatsState.Loading,
                )
            } else {
                PhotoDetailsContent.Loading
            }
        }

        fun toLoadingContent(
            current: PhotoDetailsContent,
            forceRefresh: Boolean,
        ): PhotoDetailsContent =
            when (current) {
                PhotoDetailsContent.Loading, is PhotoDetailsContent.Error -> PhotoDetailsContent.Loading
                is PhotoDetailsContent.Ready ->
                    current.copy(
                        detailsSync = DetailsSyncState.Loading,
                        stats =
                            if (forceRefresh || current.stats !is PhotoStatsState.Loaded) {
                                PhotoStatsState.Loading
                            } else {
                                current.stats
                            },
                    )
            }
    }
}
