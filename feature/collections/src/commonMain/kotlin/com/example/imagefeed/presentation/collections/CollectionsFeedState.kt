package com.example.imagefeed.presentation.collections

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.mvi.UiState

sealed interface CollectionsFeedState : UiState {
    data object Loading : CollectionsFeedState

    data object Empty : CollectionsFeedState

    data class Error(
        val error: AppError,
    ) : CollectionsFeedState

    data class Content(
        val collections: List<PhotoCollection>,
        val page: Int,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : CollectionsFeedState
}
