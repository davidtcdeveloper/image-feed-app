package com.example.imagefeed.presentation.profile

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.mvi.UiState
import com.example.imagefeed.profile.model.UserStats

enum class ProfileTab { PORTFOLIO, LIKES, COLLECTIONS, INSIGHTS }

sealed interface ProfilePhotosTabState {
    data object Idle : ProfilePhotosTabState

    data object Loading : ProfilePhotosTabState

    data object Empty : ProfilePhotosTabState

    data class Error(
        val error: AppError,
    ) : ProfilePhotosTabState

    data class Loaded(
        val photos: List<Photo>,
        val page: Int = 1,
        val pagination: PaginationState = PaginationState.Idle,
    ) : ProfilePhotosTabState
}

sealed interface ProfileCollectionsTabState {
    data object Idle : ProfileCollectionsTabState

    data object Loading : ProfileCollectionsTabState

    data object Empty : ProfileCollectionsTabState

    data class Error(
        val error: AppError,
    ) : ProfileCollectionsTabState

    data class Loaded(
        val collections: List<PhotoCollection>,
        val page: Int = 1,
        val pagination: PaginationState = PaginationState.Idle,
    ) : ProfileCollectionsTabState
}

sealed interface ProfileInsightsState {
    data object Idle : ProfileInsightsState

    data object Loading : ProfileInsightsState

    data class Loaded(
        val stats: UserStats,
    ) : ProfileInsightsState

    data class Error(
        val error: AppError,
    ) : ProfileInsightsState
}

sealed interface UserProfileState : UiState {
    data object Loading : UserProfileState

    data class Error(
        val error: AppError,
    ) : UserProfileState

    data class Content(
        val user: User,
        val activeTab: ProfileTab = ProfileTab.PORTFOLIO,
        val isRefreshing: Boolean = false,
        val portfolio: ProfilePhotosTabState = ProfilePhotosTabState.Idle,
        val likes: ProfilePhotosTabState = ProfilePhotosTabState.Idle,
        val collections: ProfileCollectionsTabState = ProfileCollectionsTabState.Idle,
        val insights: ProfileInsightsState = ProfileInsightsState.Idle,
    ) : UserProfileState
}
