package com.example.imagefeed.presentation.mvi

/**
 * Represents the incremental loading state for paginated feeds and lists.
 *
 * Transient pagination errors are emitted as [UiEffect]s and reset pagination to [Idle]
 * so scroll-to-bottom retries cleanly without coupling `:core-mvi` to `:core-model`.
 */
sealed interface PaginationState {
    data object Idle : PaginationState

    data object Loading : PaginationState

    data object EndReached : PaginationState
}
