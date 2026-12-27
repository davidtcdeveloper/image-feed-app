package com.example.imagefeed.presentation.collection

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.mvi.UiState

data class CollectionDetailState(
    val header: CollectionHeaderState = CollectionHeaderState.Loading,
    val photos: CollectionPhotosState = CollectionPhotosState.Loading,
    val isRefreshing: Boolean = false,
) : UiState

sealed interface CollectionHeaderState {
    data object Loading : CollectionHeaderState

    data class Loaded(
        val collection: PhotoCollection,
        val related: List<PhotoCollection> = emptyList(),
        val isLoadingRelated: Boolean = false,
    ) : CollectionHeaderState

    data class Error(
        val error: AppError,
    ) : CollectionHeaderState
}

sealed interface CollectionPhotosState {
    data object Loading : CollectionPhotosState

    data object Empty : CollectionPhotosState

    data class Error(
        val error: AppError,
    ) : CollectionPhotosState

    data class Content(
        val photos: List<Photo>,
        val page: Int,
        val pagination: PaginationState = PaginationState.Idle,
    ) : CollectionPhotosState
}
