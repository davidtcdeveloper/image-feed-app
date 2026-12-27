package com.example.imagefeed.presentation.random

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.presentation.mvi.UiState

sealed interface RandomPhotoState : UiState {
    data object Idle : RandomPhotoState

    data object Loading : RandomPhotoState

    data class Loaded(
        val photo: Photo,
    ) : RandomPhotoState

    data class Error(
        val error: AppError,
    ) : RandomPhotoState
}
