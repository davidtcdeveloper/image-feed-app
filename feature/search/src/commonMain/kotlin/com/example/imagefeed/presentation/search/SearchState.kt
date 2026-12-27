package com.example.imagefeed.presentation.search

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.mvi.UiState

enum class SearchTab { PHOTOS, COLLECTIONS, USERS }

enum class SearchColorFilter(
    val apiValue: String,
) {
    ANY(""),
    BLACK_AND_WHITE("black_and_white"),
    BLACK("black"),
    WHITE("white"),
    YELLOW("yellow"),
    ORANGE("orange"),
    RED("red"),
    PURPLE("purple"),
    MAGENTA("magenta"),
    GREEN("green"),
    TEAL("teal"),
    BLUE("blue"),
}

enum class SearchOrientationFilter(
    val apiValue: String,
) {
    ANY(""),
    LANDSCAPE("landscape"),
    PORTRAIT("portrait"),
}

enum class SearchOrderBy(
    val apiValue: String,
) {
    RELEVANT("relevant"),
    LATEST("latest"),
}

data class SearchFilters(
    val orderBy: SearchOrderBy = SearchOrderBy.RELEVANT,
    val color: SearchColorFilter = SearchColorFilter.ANY,
    val orientation: SearchOrientationFilter = SearchOrientationFilter.ANY,
    val contentFilter: String = "low",
) {
    constructor() : this(
        orderBy = SearchOrderBy.RELEVANT,
        color = SearchColorFilter.ANY,
        orientation = SearchOrientationFilter.ANY,
        contentFilter = "low",
    )
}

sealed interface PhotoSearchTabState {
    data object Idle : PhotoSearchTabState

    data object Loading : PhotoSearchTabState

    data object Empty : PhotoSearchTabState

    data class Error(
        val error: AppError,
    ) : PhotoSearchTabState

    data class Content(
        val photos: List<Photo>,
        val page: Int = 1,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : PhotoSearchTabState
}

sealed interface CollectionSearchTabState {
    data object Idle : CollectionSearchTabState

    data object Loading : CollectionSearchTabState

    data object Empty : CollectionSearchTabState

    data class Error(
        val error: AppError,
    ) : CollectionSearchTabState

    data class Content(
        val collections: List<CollectionSummary>,
        val page: Int = 1,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : CollectionSearchTabState
}

sealed interface UserSearchTabState {
    data object Idle : UserSearchTabState

    data object Loading : UserSearchTabState

    data object Empty : UserSearchTabState

    data class Error(
        val error: AppError,
    ) : UserSearchTabState

    data class Content(
        val users: List<User>,
        val page: Int = 1,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : UserSearchTabState
}

data class UnifiedSearchState(
    val query: String = "",
    val isSearchActive: Boolean = false,
    val activeTab: SearchTab = SearchTab.PHOTOS,
    val filters: SearchFilters = SearchFilters(),
    val photos: PhotoSearchTabState = PhotoSearchTabState.Idle,
    val collections: CollectionSearchTabState = CollectionSearchTabState.Idle,
    val users: UserSearchTabState = UserSearchTabState.Idle,
    val searchHistory: List<String> = emptyList(),
) : UiState

typealias SearchState = UnifiedSearchState
