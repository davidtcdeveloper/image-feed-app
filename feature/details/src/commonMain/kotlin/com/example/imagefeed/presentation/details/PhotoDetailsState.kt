package com.example.imagefeed.presentation.details

import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.presentation.mvi.UiState

data class PhotoDetailsState(
    val isFavorite: Boolean = false,
    val content: PhotoDetailsContent = PhotoDetailsContent.Loading,
) : UiState

sealed interface PhotoDetailsContent {
    data object Loading : PhotoDetailsContent

    data class Error(
        val error: AppError,
    ) : PhotoDetailsContent

    data class Ready(
        val photo: Photo,
        val detailsSync: DetailsSyncState = DetailsSyncState.Idle,
        val stats: PhotoStatsState = PhotoStatsState.Loading,
    ) : PhotoDetailsContent
}

sealed interface DetailsSyncState {
    data object Idle : DetailsSyncState

    data object Loading : DetailsSyncState

    data class Failed(
        val error: AppError,
    ) : DetailsSyncState
}

sealed interface PhotoStatsState {
    data object Loading : PhotoStatsState

    data class Loaded(
        val stats: PhotoStats,
    ) : PhotoStatsState

    data class Failed(
        val error: AppError,
    ) : PhotoStatsState
}
