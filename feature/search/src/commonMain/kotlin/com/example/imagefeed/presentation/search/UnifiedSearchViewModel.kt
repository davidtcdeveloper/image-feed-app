package com.example.imagefeed.presentation.search

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.core.network.filterDistinctAgainst
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.mvi.MviViewModel
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.search.data.SearchRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@Inject
class UnifiedSearchViewModel(
    private val repository: SearchRepository,
) : MviViewModel<UnifiedSearchState, UnifiedSearchIntent, UnifiedSearchEffect>(UnifiedSearchState()) {
    private var searchJob: Job? = null
    private var pageJob: Job? = null

    override fun dispatch(intent: UnifiedSearchIntent) {
        when (intent) {
            is UnifiedSearchIntent.UpdateQuery -> updateQuery(intent.query)
            is UnifiedSearchIntent.SelectSearchType -> setTab(intent.type)
            is UnifiedSearchIntent.SelectColor -> selectColor(intent.color)
            is UnifiedSearchIntent.SelectOrientation ->
                applyFilters(state.value.filters.copy(orientation = intent.orientation))
            is UnifiedSearchIntent.ApplyFilters -> applyFilters(intent.filters)
            is UnifiedSearchIntent.SetSearchActive -> setSearchActive(intent.active)
            is UnifiedSearchIntent.SubmitSearch -> submitSearch(intent.query)
            is UnifiedSearchIntent.LoadNextPage -> loadNextPage()
            is UnifiedSearchIntent.ClearSearch -> clearSearch()
            is UnifiedSearchIntent.Refresh -> refresh()
            is UnifiedSearchIntent.AddHistoryEntry -> addHistoryEntry(intent.entry)
            is UnifiedSearchIntent.RemoveHistoryEntry -> removeHistoryEntry(intent.entry)
            is UnifiedSearchIntent.ClearHistory -> clearHistory()
        }
    }

    private fun selectColor(color: SearchColorFilter) {
        if (color != SearchColorFilter.ANY && state.value.activeTab != SearchTab.PHOTOS) {
            setTab(SearchTab.PHOTOS)
        }
        applyFilters(state.value.filters.copy(color = color))
    }

    private fun setSearchActive(active: Boolean) {
        if (state.value.isSearchActive == active) return
        updateState { it.copy(isSearchActive = active) }
    }

    private fun submitSearch(query: String) {
        updateState { it.copy(isSearchActive = false, query = query) }
        sendEffect(UnifiedSearchEffect.DismissKeyboard)
        searchJob?.cancel()
        pageJob?.cancel()
        if (query.isBlank()) {
            clearSearch()
            return
        }
        addHistoryEntry(query)
        performSearch(query, resetOtherTabs = true)
    }

    private fun updateQuery(newQuery: String) {
        updateState { it.copy(query = newQuery) }
        searchJob?.cancel()
        pageJob?.cancel()
        if (newQuery.isBlank()) {
            clearSearch()
            return
        }
        searchJob =
            viewModelScope.launch {
                delay(300.milliseconds)
                performSearch(newQuery, resetOtherTabs = true)
            }
    }

    private fun clearSearch() {
        searchJob?.cancel()
        pageJob?.cancel()
        updateState {
            it.copy(
                query = "",
                photos = PhotoSearchTabState.Idle,
                collections = CollectionSearchTabState.Idle,
                users = UserSearchTabState.Idle,
            )
        }
    }

    private fun setTab(tab: SearchTab) {
        if (state.value.activeTab == tab) return
        searchJob?.cancel()
        pageJob?.cancel()

        updateState { current ->
            current.copy(
                activeTab = tab,
                photos = if (current.activeTab == SearchTab.PHOTOS) current.photos.onTabDeselected() else current.photos,
                collections =
                    if (current.activeTab == SearchTab.COLLECTIONS) {
                        current.collections.onTabDeselected()
                    } else {
                        current.collections
                    },
                users = if (current.activeTab == SearchTab.USERS) current.users.onTabDeselected() else current.users,
            )
        }

        val updated = state.value
        if (updated.query.isNotBlank() && updated.activeTabNeedsLoad()) {
            performSearch(updated.query, resetOtherTabs = false)
        }
    }

    private fun applyFilters(filters: SearchFilters) {
        updateState { it.copy(filters = filters, photos = PhotoSearchTabState.Idle) }
        val current = state.value
        if (current.query.isNotBlank() && current.activeTab == SearchTab.PHOTOS) {
            performSearch(current.query, resetOtherTabs = false)
        }
    }

    private fun loadNextPage() {
        val current = state.value
        if (current.query.isBlank()) return
        val nextPage = current.nextPageIfEligible() ?: return
        val activeTab = current.activeTab

        updateState { it.withTabPagination(activeTab, PaginationState.Loading) }
        pageJob?.cancel()
        pageJob =
            viewModelScope.launch {
                try {
                    fetchAndAppendPage(activeTab, current.query, nextPage, current.filters)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { it.withTabPagination(activeTab, PaginationState.Idle) }
                    sendEffect(UnifiedSearchEffect.ShowError(appError))
                }
            }
    }

    private suspend fun fetchAndAppendPage(
        tab: SearchTab,
        query: String,
        nextPage: Int,
        filters: SearchFilters,
    ) {
        when (tab) {
            SearchTab.PHOTOS -> {
                val response = searchPhotosAtBoundary(query, nextPage, filters)
                updateState { current ->
                    val tabState = current.photos as? PhotoSearchTabState.Content ?: return@updateState current
                    val uniqueNew = response.results.filterDistinctAgainst(tabState.photos) { it.id }
                    val reachedEnd = hasReachedEnd(response, nextPage, uniqueNew.isEmpty())
                    current.copy(
                        photos =
                            tabState.copy(
                                photos = tabState.photos + uniqueNew,
                                page = nextPage,
                                pagination = if (reachedEnd) PaginationState.EndReached else PaginationState.Idle,
                            ),
                    )
                }
            }
            SearchTab.COLLECTIONS -> {
                val response = repository.searchCollections(query, nextPage, PAGE_SIZE)
                updateState { current ->
                    val tabState = current.collections as? CollectionSearchTabState.Content ?: return@updateState current
                    val uniqueNew = response.results.filterDistinctAgainst(tabState.collections) { it.id }
                    val reachedEnd = hasReachedEnd(response, nextPage, uniqueNew.isEmpty())
                    current.copy(
                        collections =
                            tabState.copy(
                                collections = tabState.collections + uniqueNew,
                                page = nextPage,
                                pagination = if (reachedEnd) PaginationState.EndReached else PaginationState.Idle,
                            ),
                    )
                }
            }
            SearchTab.USERS -> {
                val response = repository.searchUsers(query, nextPage, PAGE_SIZE)
                updateState { current ->
                    val tabState = current.users as? UserSearchTabState.Content ?: return@updateState current
                    val uniqueNew = response.results.filterDistinctAgainst(tabState.users) { it.id }
                    val reachedEnd = hasReachedEnd(response, nextPage, uniqueNew.isEmpty())
                    current.copy(
                        users =
                            tabState.copy(
                                users = tabState.users + uniqueNew,
                                page = nextPage,
                                pagination = if (reachedEnd) PaginationState.EndReached else PaginationState.Idle,
                            ),
                    )
                }
            }
        }
    }

    private fun addHistoryEntry(entry: String) {
        if (entry.isBlank()) return
        updateState {
            val updated = (listOf(entry) + it.searchHistory.filter { item -> item != entry }).take(8)
            it.copy(searchHistory = updated)
        }
    }

    private fun removeHistoryEntry(entry: String) {
        updateState {
            it.copy(searchHistory = it.searchHistory.filter { item -> item != entry })
        }
    }

    private fun clearHistory() {
        updateState { it.copy(searchHistory = emptyList()) }
    }

    private fun refresh() {
        val current = state.value
        val query = current.query
        if (query.isBlank() || current.isActiveTabBusy()) return

        searchJob?.cancel()
        pageJob?.cancel()
        val activeTab = current.activeTab
        updateState { it.withTabRefreshing(activeTab) }

        searchJob =
            viewModelScope.launch {
                try {
                    fetchFirstPage(activeTab, query, current.filters, guardQueryMatch = true)
                    sendEffect(UnifiedSearchEffect.ScrollToTop)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { it.withTabRefreshError(activeTab, appError) }
                    sendEffect(UnifiedSearchEffect.ShowError(appError))
                }
            }
    }

    private fun performSearch(
        query: String,
        resetOtherTabs: Boolean,
    ) {
        addHistoryEntry(query)
        val activeTab = state.value.activeTab

        updateState { it.withTabLoading(activeTab, resetOtherTabs) }

        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                try {
                    fetchFirstPage(activeTab, query, state.value.filters, guardQueryMatch = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { it.withTabError(activeTab, appError) }
                    sendEffect(UnifiedSearchEffect.ShowError(appError))
                }
            }
    }

    private suspend fun fetchFirstPage(
        tab: SearchTab,
        query: String,
        filters: SearchFilters,
        guardQueryMatch: Boolean,
    ) {
        when (tab) {
            SearchTab.PHOTOS -> {
                val response = searchPhotosAtBoundary(query, 1, filters)
                val distinct = response.results.distinctBy { it.id }
                updateState { current ->
                    if (guardQueryMatch && current.query != query) return@updateState current
                    current.copy(photos = toPhotoContentOrEmpty(distinct, response.totalPages))
                }
            }
            SearchTab.COLLECTIONS -> {
                val response = repository.searchCollections(query, 1, PAGE_SIZE)
                val distinct = response.results.distinctBy { it.id }
                updateState { current ->
                    if (guardQueryMatch && current.query != query) return@updateState current
                    current.copy(collections = toCollectionContentOrEmpty(distinct, response.totalPages))
                }
            }
            SearchTab.USERS -> {
                val response = repository.searchUsers(query, 1, PAGE_SIZE)
                val distinct = response.results.distinctBy { it.id }
                updateState { current ->
                    if (guardQueryMatch && current.query != query) return@updateState current
                    current.copy(users = toUserContentOrEmpty(distinct, response.totalPages))
                }
            }
        }
    }

    private suspend fun searchPhotosAtBoundary(
        query: String,
        page: Int,
        filters: SearchFilters,
    ) = repository.searchPhotos(
        query = query,
        page = page,
        perPage = PAGE_SIZE,
        orderBy = filters.orderBy.apiValue,
        color = filters.color.apiValue.ifEmpty { null },
        orientation = filters.orientation.apiValue.ifEmpty { null },
        contentFilter = filters.contentFilter,
    )

    override fun teardown() {
        super.teardown()
        searchJob?.cancel()
        pageJob?.cancel()
    }

    private companion object {
        const val PAGE_SIZE = 15
    }
}

private const val RETAINED_ITEM_LIMIT = 20

private fun <T> hasReachedEnd(
    response: SearchResponse<T>,
    nextPage: Int,
    noNewItems: Boolean,
): Boolean =
    response.results.isEmpty() ||
        nextPage >= response.totalPages ||
        (response.results.isNotEmpty() && noNewItems)

private fun toPhotoContentOrEmpty(
    distinct: List<Photo>,
    totalPages: Int,
): PhotoSearchTabState =
    if (distinct.isEmpty()) {
        PhotoSearchTabState.Empty
    } else {
        PhotoSearchTabState.Content(
            photos = distinct,
            page = 1,
            pagination = if (totalPages <= 1) PaginationState.EndReached else PaginationState.Idle,
        )
    }

private fun toCollectionContentOrEmpty(
    distinct: List<CollectionSummary>,
    totalPages: Int,
): CollectionSearchTabState =
    if (distinct.isEmpty()) {
        CollectionSearchTabState.Empty
    } else {
        CollectionSearchTabState.Content(
            collections = distinct,
            page = 1,
            pagination = if (totalPages <= 1) PaginationState.EndReached else PaginationState.Idle,
        )
    }

private fun toUserContentOrEmpty(
    distinct: List<User>,
    totalPages: Int,
): UserSearchTabState =
    if (distinct.isEmpty()) {
        UserSearchTabState.Empty
    } else {
        UserSearchTabState.Content(
            users = distinct,
            page = 1,
            pagination = if (totalPages <= 1) PaginationState.EndReached else PaginationState.Idle,
        )
    }

private fun UnifiedSearchState.nextPageIfEligible(): Int? =
    when (activeTab) {
        SearchTab.PHOTOS ->
            (photos as? PhotoSearchTabState.Content)
                ?.takeIf { !it.isRefreshing && it.pagination == PaginationState.Idle }
                ?.let { it.page + 1 }
        SearchTab.COLLECTIONS ->
            (collections as? CollectionSearchTabState.Content)
                ?.takeIf { !it.isRefreshing && it.pagination == PaginationState.Idle }
                ?.let { it.page + 1 }
        SearchTab.USERS ->
            (users as? UserSearchTabState.Content)
                ?.takeIf { !it.isRefreshing && it.pagination == PaginationState.Idle }
                ?.let { it.page + 1 }
    }

private fun UnifiedSearchState.withTabPagination(
    tab: SearchTab,
    pagination: PaginationState,
): UnifiedSearchState =
    when (tab) {
        SearchTab.PHOTOS ->
            (photos as? PhotoSearchTabState.Content)?.let { copy(photos = it.copy(pagination = pagination)) } ?: this
        SearchTab.COLLECTIONS ->
            (collections as? CollectionSearchTabState.Content)?.let {
                copy(collections = it.copy(pagination = pagination))
            } ?: this
        SearchTab.USERS ->
            (users as? UserSearchTabState.Content)?.let { copy(users = it.copy(pagination = pagination)) } ?: this
    }

private fun UnifiedSearchState.withTabLoading(
    activeTab: SearchTab,
    resetOtherTabs: Boolean,
): UnifiedSearchState =
    copy(
        photos =
            when {
                activeTab == SearchTab.PHOTOS -> PhotoSearchTabState.Loading
                resetOtherTabs -> PhotoSearchTabState.Idle
                else -> photos
            },
        collections =
            when {
                activeTab == SearchTab.COLLECTIONS -> CollectionSearchTabState.Loading
                resetOtherTabs -> CollectionSearchTabState.Idle
                else -> collections
            },
        users =
            when {
                activeTab == SearchTab.USERS -> UserSearchTabState.Loading
                resetOtherTabs -> UserSearchTabState.Idle
                else -> users
            },
    )

private fun UnifiedSearchState.withTabRefreshing(tab: SearchTab): UnifiedSearchState =
    when (tab) {
        SearchTab.PHOTOS ->
            copy(
                photos =
                    (photos as? PhotoSearchTabState.Content)?.copy(isRefreshing = true)
                        ?: PhotoSearchTabState.Loading,
            )
        SearchTab.COLLECTIONS ->
            copy(
                collections =
                    (collections as? CollectionSearchTabState.Content)?.copy(isRefreshing = true)
                        ?: CollectionSearchTabState.Loading,
            )
        SearchTab.USERS ->
            copy(
                users =
                    (users as? UserSearchTabState.Content)?.copy(isRefreshing = true)
                        ?: UserSearchTabState.Loading,
            )
    }

private fun UnifiedSearchState.withTabRefreshError(
    tab: SearchTab,
    appError: AppError,
): UnifiedSearchState =
    when (tab) {
        SearchTab.PHOTOS ->
            copy(
                photos =
                    (photos as? PhotoSearchTabState.Content)?.copy(isRefreshing = false)
                        ?: PhotoSearchTabState.Error(appError),
            )
        SearchTab.COLLECTIONS ->
            copy(
                collections =
                    (collections as? CollectionSearchTabState.Content)?.copy(isRefreshing = false)
                        ?: CollectionSearchTabState.Error(appError),
            )
        SearchTab.USERS ->
            copy(
                users =
                    (users as? UserSearchTabState.Content)?.copy(isRefreshing = false)
                        ?: UserSearchTabState.Error(appError),
            )
    }

private fun UnifiedSearchState.withTabError(
    tab: SearchTab,
    appError: AppError,
): UnifiedSearchState =
    when (tab) {
        SearchTab.PHOTOS -> copy(photos = PhotoSearchTabState.Error(appError))
        SearchTab.COLLECTIONS -> copy(collections = CollectionSearchTabState.Error(appError))
        SearchTab.USERS -> copy(users = UserSearchTabState.Error(appError))
    }

private fun UnifiedSearchState.activeTabNeedsLoad(): Boolean =
    when (activeTab) {
        SearchTab.PHOTOS -> photos is PhotoSearchTabState.Idle || photos is PhotoSearchTabState.Error
        SearchTab.COLLECTIONS ->
            collections is CollectionSearchTabState.Idle || collections is CollectionSearchTabState.Error
        SearchTab.USERS -> users is UserSearchTabState.Idle || users is UserSearchTabState.Error
    }

private fun UnifiedSearchState.isActiveTabBusy(): Boolean =
    when (activeTab) {
        SearchTab.PHOTOS ->
            photos is PhotoSearchTabState.Loading ||
                (photos as? PhotoSearchTabState.Content)?.let {
                    it.isRefreshing || it.pagination == PaginationState.Loading
                } == true
        SearchTab.COLLECTIONS ->
            collections is CollectionSearchTabState.Loading ||
                (collections as? CollectionSearchTabState.Content)?.let {
                    it.isRefreshing || it.pagination == PaginationState.Loading
                } == true
        SearchTab.USERS ->
            users is UserSearchTabState.Loading ||
                (users as? UserSearchTabState.Content)?.let {
                    it.isRefreshing || it.pagination == PaginationState.Loading
                } == true
    }

private fun PhotoSearchTabState.onTabDeselected(): PhotoSearchTabState =
    when (this) {
        PhotoSearchTabState.Loading -> PhotoSearchTabState.Idle
        is PhotoSearchTabState.Content ->
            if (photos.size > RETAINED_ITEM_LIMIT) {
                PhotoSearchTabState.Content(
                    photos = photos.take(RETAINED_ITEM_LIMIT),
                    page = 1,
                    isRefreshing = false,
                    pagination = PaginationState.Idle,
                )
            } else {
                copy(
                    isRefreshing = false,
                    pagination = if (pagination == PaginationState.Loading) PaginationState.Idle else pagination,
                )
            }
        else -> this
    }

private fun CollectionSearchTabState.onTabDeselected(): CollectionSearchTabState =
    when (this) {
        CollectionSearchTabState.Loading -> CollectionSearchTabState.Idle
        is CollectionSearchTabState.Content ->
            if (collections.size > RETAINED_ITEM_LIMIT) {
                CollectionSearchTabState.Content(
                    collections = collections.take(RETAINED_ITEM_LIMIT),
                    page = 1,
                    isRefreshing = false,
                    pagination = PaginationState.Idle,
                )
            } else {
                copy(
                    isRefreshing = false,
                    pagination = if (pagination == PaginationState.Loading) PaginationState.Idle else pagination,
                )
            }
        else -> this
    }

private fun UserSearchTabState.onTabDeselected(): UserSearchTabState =
    when (this) {
        UserSearchTabState.Loading -> UserSearchTabState.Idle
        is UserSearchTabState.Content ->
            if (users.size > RETAINED_ITEM_LIMIT) {
                UserSearchTabState.Content(
                    users = users.take(RETAINED_ITEM_LIMIT),
                    page = 1,
                    isRefreshing = false,
                    pagination = PaginationState.Idle,
                )
            } else {
                copy(
                    isRefreshing = false,
                    pagination = if (pagination == PaginationState.Loading) PaginationState.Idle else pagination,
                )
            }
        else -> this
    }
