package com.example.imagefeed.presentation.favorites

import com.example.imagefeed.model.Photo
import com.example.imagefeed.presentation.mvi.UiState

sealed interface FavoritesState : UiState {
    data object Loading : FavoritesState

    data object Empty : FavoritesState

    data class Content(
        val photos: List<Photo>,
    ) : FavoritesState
}
