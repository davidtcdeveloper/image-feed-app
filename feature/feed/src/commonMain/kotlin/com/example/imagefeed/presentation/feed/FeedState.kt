package com.example.imagefeed.presentation.feed

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.Topic
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.mvi.UiState

data class FeedState(
    val selectedTopicSlug: String = "editorial",
    val topics: TopicsState = TopicsState.Loading,
    val feed: FeedContentState = FeedContentState.Loading,
) : UiState

sealed interface TopicsState {
    data object Loading : TopicsState

    data class Loaded(
        val topics: List<Topic>,
    ) : TopicsState

    data class Error(
        val error: AppError,
    ) : TopicsState
}

sealed interface FeedContentState {
    data object Loading : FeedContentState

    data object Empty : FeedContentState

    data class Error(
        val error: AppError,
    ) : FeedContentState

    data class Content(
        val photos: List<Photo>,
        val page: Int,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : FeedContentState
}
