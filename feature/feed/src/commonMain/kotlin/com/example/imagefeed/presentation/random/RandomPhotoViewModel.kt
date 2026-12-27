package com.example.imagefeed.presentation.random

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.AppError
import com.example.imagefeed.presentation.mvi.MviViewModel
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@AssistedInject
class RandomPhotoViewModel(
    private val repository: FeedRepository,
    private val downloadTracker: PhotoDownloadTracker,
    @Assisted private val autoFetchOnInit: Boolean = true,
) : MviViewModel<RandomPhotoState, RandomPhotoIntent, RandomPhotoEffect>(RandomPhotoState.Idle) {
    @AssistedFactory
    interface Factory {
        fun create(autoFetchOnInit: Boolean): RandomPhotoViewModel
    }

    private var fetchJob: Job? = null

    init {
        if (autoFetchOnInit) {
            dispatch(RandomPhotoIntent.FetchRandomPhoto())
        }
    }

    override fun dispatch(intent: RandomPhotoIntent) {
        when (intent) {
            is RandomPhotoIntent.FetchRandomPhoto -> fetchRandomPhoto(intent.query, intent.orientation)
            is RandomPhotoIntent.TrackDownload -> trackDownload()
        }
    }

    private fun fetchRandomPhoto(
        query: String? = null,
        orientation: String? = null,
    ) {
        if (state.value is RandomPhotoState.Loading) return
        fetchJob?.cancel()
        updateState { RandomPhotoState.Loading }

        fetchJob =
            viewModelScope.launch {
                try {
                    val photos = repository.getRandomPhotos(orientation = orientation, query = query, count = 1)
                    val photo = photos.firstOrNull()
                    if (photo != null) {
                        updateState { RandomPhotoState.Loaded(photo) }
                        sendEffect(RandomPhotoEffect.PhotoFetched(photo.id))
                    } else {
                        val error = AppError.NotFound
                        updateState { RandomPhotoState.Error(error) }
                        sendEffect(RandomPhotoEffect.FetchFailed(error))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { RandomPhotoState.Error(appError) }
                    sendEffect(RandomPhotoEffect.FetchFailed(appError))
                }
            }
    }

    private fun trackDownload() {
        val current = state.value
        if (current is RandomPhotoState.Loaded) {
            viewModelScope.launch {
                downloadTracker.trackDownload(current.photo.links.downloadLocation)
            }
        }
    }

    override fun teardown() {
        super.teardown()
        fetchJob?.cancel()
    }
}
