package com.example.imagefeed.android.features.search

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.ExpandedDockedSearchBar
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.example.imagefeed.android.R
import com.example.imagefeed.android.adaptive.LocalAdaptiveLayoutInfo
import com.example.imagefeed.android.adaptive.calculateBottomContentPadding
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.designsystem.SatinHeaderScaffold
import com.example.imagefeed.android.designsystem.SatinPullToRefreshBox
import com.example.imagefeed.android.theme.ExpressiveLoadingIndicator
import com.example.imagefeed.android.util.CollectionMosaicCardSkeleton
import com.example.imagefeed.android.util.PhotoGridSkeleton
import com.example.imagefeed.android.util.localizedMessage
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.search.CollectionSearchTabState
import com.example.imagefeed.presentation.search.PhotoSearchTabState
import com.example.imagefeed.presentation.search.SearchColorFilter
import com.example.imagefeed.presentation.search.SearchFilters
import com.example.imagefeed.presentation.search.SearchState
import com.example.imagefeed.presentation.search.SearchTab
import com.example.imagefeed.presentation.search.UnifiedSearchEffect
import com.example.imagefeed.presentation.search.UnifiedSearchIntent
import com.example.imagefeed.presentation.search.UnifiedSearchViewModel
import com.example.imagefeed.presentation.search.UserSearchTabState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.roundToInt
import com.example.imagefeed.android.core.ui.R as CoreUiR

private const val SKELETON_COLLECTION_COUNT = 4
private val SEARCH_BAR_MAX_WIDTH = 720.dp
internal const val SEARCH_BAR_TAG = "search_bar"
internal const val EXPANDED_SEARCH_BAR_TAG = "expanded_search_bar"

data class SearchFocusConfig(
    val searchFocusNonce: Long = 0L,
    val onSearchFocusConsumed: () -> Unit = {},
    val onInputFocusChanged: (Boolean) -> Unit = {},
)

data class SearchCallbacks(
    val onBack: () -> Unit,
    val onPhotoClick: (Photo) -> Unit,
    val onUserClick: (User) -> Unit,
    val onCollectionClick: (CollectionSummary) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreen(
    initialQuery: String = "",
    viewModel: UnifiedSearchViewModel,
    reselectEvents: Flow<Unit>? = null,
    refreshEvents: Flow<Unit> = emptyFlow(),
    focusConfig: SearchFocusConfig = SearchFocusConfig(),
    callbacks: SearchCallbacks,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is UnifiedSearchEffect.DismissKeyboard -> Unit
                is UnifiedSearchEffect.ScrollToTop -> Unit
                is UnifiedSearchEffect.ShowError -> Unit
            }
        }
    }

    LaunchedEffect(refreshEvents) {
        refreshEvents.collect {
            viewModel.dispatch(UnifiedSearchIntent.Refresh)
        }
    }

    val navigationEventState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = state.isSearchActive,
        onBackCompleted = {
            viewModel.dispatch(UnifiedSearchIntent.SetSearchActive(false))
        },
    )

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotEmpty()) {
            viewModel.dispatch(UnifiedSearchIntent.UpdateQuery(initialQuery))
        }
    }

    SearchScreenContent(
        state = state,
        reselectEvents = reselectEvents,
        focusConfig = focusConfig,
        onQueryChange = { viewModel.dispatch(UnifiedSearchIntent.UpdateQuery(it)) },
        onSearchSubmit = { viewModel.dispatch(UnifiedSearchIntent.SubmitSearch(it)) },
        onSetSearchActive = { viewModel.dispatch(UnifiedSearchIntent.SetSearchActive(it)) },
        onSelectColor = { viewModel.dispatch(UnifiedSearchIntent.SelectColor(it)) },
        onSelectSearchType = { viewModel.dispatch(UnifiedSearchIntent.SelectSearchType(it)) },
        onApplyFilters = { viewModel.dispatch(UnifiedSearchIntent.ApplyFilters(it)) },
        onRefresh = { viewModel.dispatch(UnifiedSearchIntent.Refresh) },
        onLoadMore = { viewModel.dispatch(UnifiedSearchIntent.LoadNextPage) },
        onRemoveHistoryEntry = { viewModel.dispatch(UnifiedSearchIntent.RemoveHistoryEntry(it)) },
        onClearHistory = { viewModel.dispatch(UnifiedSearchIntent.ClearHistory) },
        onBack = callbacks.onBack,
        onPhotoClick = callbacks.onPhotoClick,
        onUserClick = callbacks.onUserClick,
        onCollectionClick = callbacks.onCollectionClick,
    )
}

@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreenContent(
    state: SearchState,
    reselectEvents: Flow<Unit>? = null,
    focusConfig: SearchFocusConfig = SearchFocusConfig(),
    onQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onSetSearchActive: (Boolean) -> Unit,
    onSelectColor: (SearchColorFilter) -> Unit,
    onSelectSearchType: (SearchTab) -> Unit,
    onApplyFilters: (SearchFilters) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRemoveHistoryEntry: (String) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onUserClick: (User) -> Unit,
    onCollectionClick: (CollectionSummary) -> Unit,
) {
    var showFiltersSheet by remember { mutableStateOf(false) }
    val pullToRefreshState = rememberPullToRefreshState()
    val haptic = LocalHapticFeedback.current
    val adaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current
    val isCompact = adaptiveLayoutInfo.isCompactWidth
    val isInspection = LocalInspectionMode.current
    val isInTouchMode = LocalInputModeManager.current.inputMode == InputMode.Touch

    LaunchedEffect(pullToRefreshState.distanceFraction) {
        if (pullToRefreshState.distanceFraction >= 1f) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val currentQuery by rememberUpdatedState(state.query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    val currentIsSearchActive by rememberUpdatedState(state.isSearchActive)
    val currentOnSetSearchActive by rememberUpdatedState(onSetSearchActive)
    val currentOnInputFocusChanged by rememberUpdatedState(focusConfig.onInputFocusChanged)
    val currentOnSearchFocusConsumed by rememberUpdatedState(focusConfig.onSearchFocusConsumed)

    var pendingFocusRequest by remember { mutableStateOf(false) }
    var isCollapsedInputFocused by remember { mutableStateOf(false) }
    var isExpandedInputFocused by remember { mutableStateOf(false) }
    val expandedFocusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose {
            currentOnInputFocusChanged(false)
        }
    }

    LaunchedEffect(focusConfig.searchFocusNonce) {
        if (focusConfig.searchFocusNonce > 0L) {
            pendingFocusRequest = true
            if (!currentIsSearchActive) {
                currentOnSetSearchActive(true)
            }
            currentOnSearchFocusConsumed()
        }
    }

    val textFieldState = rememberTextFieldState(initialText = state.query)
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { text ->
                if (text != currentQuery) {
                    currentOnQueryChange(text)
                }
            }
    }
    LaunchedEffect(state.query) {
        if (textFieldState.text.toString() != state.query) {
            textFieldState.setTextAndPlaceCursorAtEnd(state.query)
        }
    }

    val searchBarState =
        rememberSearchBarState(
            initialValue =
                if (state.isSearchActive) {
                    SearchBarValue.Expanded
                } else {
                    SearchBarValue.Collapsed
                },
        )
    if (!isInspection) {
        LaunchedEffect(state.isSearchActive) {
            if (state.isSearchActive && searchBarState.targetValue != SearchBarValue.Expanded) {
                searchBarState.animateToExpanded()
            } else if (!state.isSearchActive && searchBarState.targetValue != SearchBarValue.Collapsed) {
                searchBarState.animateToCollapsed()
            }
        }
        LaunchedEffect(searchBarState) {
            snapshotFlow { searchBarState.targetValue == SearchBarValue.Expanded }
                .distinctUntilChanged()
                .collect { expanded ->
                    if (expanded != currentIsSearchActive) {
                        currentOnSetSearchActive(expanded)
                    }
                }
        }
    }

    val searchInputField: @Composable (Boolean, Modifier, (Boolean) -> Unit, @Composable () -> Unit) -> Unit =
        { canFocus, inputModifier, onFieldFocusChanged, onExpandedInputComposed ->
            onExpandedInputComposed()
            SearchBarDefaults.InputField(
                textFieldState = textFieldState,
                searchBarState = searchBarState,
                onSearch = onSearchSubmit,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(inputModifier)
                        .onFocusChanged { onFieldFocusChanged(it.hasFocus) }
                        .focusProperties { this.canFocus = canFocus },
                placeholder = {
                    Text(
                        stringResource(R.string.search_input_prompt),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    if (state.isSearchActive) {
                        IconButton(onClick = { onSetSearchActive(false) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.search_action_collapse_accessibility),
                            )
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(CoreUiR.string.content_desc_back),
                            )
                        }
                    }
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (textFieldState.text.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    textFieldState.clearText()
                                    onQueryChange("")
                                },
                            ) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.search_action_clear_accessibility),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = { showFiltersSheet = true }) {
                            Icon(
                                // Standard List serves as an elegant filter icon
                                imageVector = Icons.AutoMirrored.Filled.List,
                                contentDescription = stringResource(R.string.search_action_filters_accessibility),
                                tint =
                                    if (state.filters !=
                                        SearchFilters()
                                    ) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                            )
                        }
                    }
                },
            )
        }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    SatinHeaderScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column(
                modifier = Modifier.windowInsetsPadding(SearchBarDefaults.windowInsets),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val allowCollapsedFocus =
                    !isInTouchMode || state.isSearchActive || searchBarState.targetValue == SearchBarValue.Expanded
                val onExpandedFocusChanged: (Boolean) -> Unit = { focused ->
                    isExpandedInputFocused = focused
                    currentOnInputFocusChanged(isCollapsedInputFocused || focused)
                }
                val onExpandedInputComposed: @Composable () -> Unit = {
                    DisposableEffect(Unit) {
                        onDispose {
                            isExpandedInputFocused = false
                            currentOnInputFocusChanged(isCollapsedInputFocused)
                        }
                    }
                    if (pendingFocusRequest) {
                        LaunchedEffect(pendingFocusRequest) {
                            runCatching { expandedFocusRequester.requestFocus() }.let { }
                            pendingFocusRequest = false
                        }
                    }
                }
                SearchBar(
                    state = searchBarState,
                    inputField = {
                        searchInputField(
                            allowCollapsedFocus,
                            Modifier,
                            { focused ->
                                isCollapsedInputFocused = focused
                                currentOnInputFocusChanged(focused || isExpandedInputFocused)
                            },
                            {},
                        )
                    },
                    modifier =
                        Modifier
                            .padding(
                                horizontal = if (isCompact) 12.dp else 16.dp,
                                vertical = 8.dp,
                            ).widthIn(max = SEARCH_BAR_MAX_WIDTH)
                            .fillMaxWidth()
                            .testTag(SEARCH_BAR_TAG),
                )
                if (isCompact) {
                    ExpandedFullScreenSearchBar(
                        state = searchBarState,
                        inputField = {
                            searchInputField(
                                true,
                                Modifier.focusRequester(expandedFocusRequester),
                                onExpandedFocusChanged,
                                onExpandedInputComposed,
                            )
                        },
                        modifier = Modifier.testTag(EXPANDED_SEARCH_BAR_TAG),
                    ) {
                        SearchSuggestionsAndHistory(
                            history = state.searchHistory,
                            onItemClick = onSearchSubmit,
                            onDeleteClick = onRemoveHistoryEntry,
                            onClearAll = onClearHistory,
                        )
                    }
                } else {
                    ExpandedDockedSearchBar(
                        state = searchBarState,
                        inputField = {
                            searchInputField(
                                true,
                                Modifier.focusRequester(expandedFocusRequester),
                                onExpandedFocusChanged,
                                onExpandedInputComposed,
                            )
                        },
                        modifier = Modifier.testTag(EXPANDED_SEARCH_BAR_TAG),
                        properties = PopupProperties(focusable = true, blurBehindRadius = 16.dp),
                    ) {
                        SearchSuggestionsAndHistory(
                            history = state.searchHistory,
                            onItemClick = onSearchSubmit,
                            onDeleteClick = onRemoveHistoryEntry,
                            onClearAll = onClearHistory,
                        )
                    }
                }

                if (!state.isSearchActive) {
                    Column(
                        modifier =
                            Modifier
                                .widthIn(max = SEARCH_BAR_MAX_WIDTH)
                                .fillMaxWidth()
                                .clipToBounds()
                                .layout { measurable, constraints ->
                                    // Quick-return via layout-phase reads (no recomposition).
                                    val placeable = measurable.measure(constraints)
                                    scrollBehavior.state.heightOffsetLimit = -placeable.height.toFloat()
                                    val visibleHeight =
                                        (placeable.height + scrollBehavior.state.heightOffset)
                                            .roundToInt()
                                            .coerceIn(0, placeable.height)
                                    layout(placeable.width, visibleHeight) {
                                        placeable.place(0, visibleHeight - placeable.height)
                                    }
                                },
                    ) {
                        SearchColorDial(
                            selectedColor = state.filters.color,
                            onSelectColor = onSelectColor,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Search Category Tabs
                        SearchTabSelector(
                            activeTab = state.activeTab,
                            onTabSelect = onSelectSearchType,
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        val headerTop = paddingValues.calculateTopPadding()
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(bottom = paddingValues.calculateBottomPadding())
                    .background(MaterialTheme.colorScheme.surface),
        ) {
            if (state.query.isBlank()) {
                if (!state.isSearchActive) {
                    Box(modifier = Modifier.padding(top = headerTop)) {
                        SearchSuggestionsAndHistory(
                            history = state.searchHistory,
                            onItemClick = onSearchSubmit,
                            onDeleteClick = onRemoveHistoryEntry,
                            onClearAll = onClearHistory,
                        )
                    }
                }
            } else {
                val isRefreshing =
                    when (state.activeTab) {
                        SearchTab.PHOTOS -> (state.photos as? PhotoSearchTabState.Content)?.isRefreshing == true
                        SearchTab.COLLECTIONS -> (state.collections as? CollectionSearchTabState.Content)?.isRefreshing == true
                        SearchTab.USERS -> (state.users as? UserSearchTabState.Content)?.isRefreshing == true
                    }
                SatinPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefresh()
                    },
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (state.activeTab) {
                        SearchTab.PHOTOS ->
                            PhotoSearchTabContent(
                                tabState = state.photos,
                                headerTop = headerTop,
                                reselectEvents = reselectEvents,
                                onLoadMore = onLoadMore,
                                onPhotoClick = onPhotoClick,
                                onUserClick = onUserClick,
                            )
                        SearchTab.COLLECTIONS ->
                            CollectionSearchTabContent(
                                tabState = state.collections,
                                headerTop = headerTop,
                                reselectEvents = reselectEvents,
                                onLoadMore = onLoadMore,
                                onCollectionClick = onCollectionClick,
                            )
                        SearchTab.USERS ->
                            UserSearchTabContent(
                                tabState = state.users,
                                headerTop = headerTop,
                                reselectEvents = reselectEvents,
                                onLoadMore = onLoadMore,
                                onUserClick = onUserClick,
                            )
                    }
                }
            }

            // Filters Drawer (Modal Bottom Sheet)
            if (showFiltersSheet) {
                SearchFiltersSheet(
                    filters = state.filters,
                    onDismiss = { showFiltersSheet = false },
                    onApply = onApplyFilters,
                )
            }
        }
    }
}

@Composable
private fun PhotoSearchTabContent(
    tabState: PhotoSearchTabState,
    headerTop: androidx.compose.ui.unit.Dp,
    reselectEvents: Flow<Unit>?,
    onLoadMore: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onUserClick: (User) -> Unit,
) {
    when (tabState) {
        PhotoSearchTabState.Idle -> Unit
        PhotoSearchTabState.Loading -> {
            Box(modifier = Modifier.padding(top = headerTop)) {
                PhotoGridSkeleton()
            }
        }
        PhotoSearchTabState.Empty -> {
            Box(modifier = Modifier.padding(top = headerTop)) {
                NoResultsView()
            }
        }
        is PhotoSearchTabState.Error -> {
            SearchErrorView(error = tabState.error, headerTop = headerTop)
        }
        is PhotoSearchTabState.Content -> {
            PhotosResultGrid(
                photos = tabState.photos,
                isLoadingMore = tabState.pagination == PaginationState.Loading,
                hasReachedEnd = tabState.pagination == PaginationState.EndReached,
                reselectEvents = reselectEvents,
                onLoadMore = onLoadMore,
                onPhotoClick = onPhotoClick,
                onUserClick = onUserClick,
            )
        }
    }
}

@Composable
private fun CollectionSearchTabContent(
    tabState: CollectionSearchTabState,
    headerTop: androidx.compose.ui.unit.Dp,
    reselectEvents: Flow<Unit>?,
    onLoadMore: () -> Unit,
    onCollectionClick: (CollectionSummary) -> Unit,
) {
    when (tabState) {
        CollectionSearchTabState.Idle -> Unit
        CollectionSearchTabState.Loading -> {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            start = 12.dp,
                            top = headerTop + 12.dp,
                            end = 12.dp,
                            bottom = calculateBottomContentPadding(12.dp),
                        ).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                repeat(SKELETON_COLLECTION_COUNT) {
                    CollectionMosaicCardSkeleton()
                }
            }
        }
        CollectionSearchTabState.Empty -> {
            Box(modifier = Modifier.padding(top = headerTop)) {
                NoResultsView()
            }
        }
        is CollectionSearchTabState.Error -> {
            SearchErrorView(error = tabState.error, headerTop = headerTop)
        }
        is CollectionSearchTabState.Content -> {
            CollectionsResultList(
                collections = tabState.collections,
                isLoadingMore = tabState.pagination == PaginationState.Loading,
                hasReachedEnd = tabState.pagination == PaginationState.EndReached,
                reselectEvents = reselectEvents,
                onLoadMore = onLoadMore,
                onCollectionClick = onCollectionClick,
            )
        }
    }
}

@Composable
private fun UserSearchTabContent(
    tabState: UserSearchTabState,
    headerTop: androidx.compose.ui.unit.Dp,
    reselectEvents: Flow<Unit>?,
    onLoadMore: () -> Unit,
    onUserClick: (User) -> Unit,
) {
    when (tabState) {
        UserSearchTabState.Idle -> Unit
        UserSearchTabState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = headerTop),
                contentAlignment = Alignment.Center,
            ) {
                ExpressiveLoadingIndicator()
            }
        }
        UserSearchTabState.Empty -> {
            Box(modifier = Modifier.padding(top = headerTop)) {
                NoResultsView()
            }
        }
        is UserSearchTabState.Error -> {
            SearchErrorView(error = tabState.error, headerTop = headerTop)
        }
        is UserSearchTabState.Content -> {
            UsersResultList(
                users = tabState.users,
                isLoadingMore = tabState.pagination == PaginationState.Loading,
                hasReachedEnd = tabState.pagination == PaginationState.EndReached,
                reselectEvents = reselectEvents,
                onLoadMore = onLoadMore,
                onUserClick = onUserClick,
            )
        }
    }
}

@Composable
private fun SearchErrorView(
    error: AppError,
    headerTop: androidx.compose.ui.unit.Dp,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = headerTop)
                .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.search_failed),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = error.localizedMessage(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "Search - Compact Light")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreenPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { _, _ ->
        SearchScreenContent(
            state = com.example.imagefeed.android.preview.FeaturePreviewFixtures.searchDiscoveryState,
            onQueryChange = {},
            onSearchSubmit = {},
            onSetSearchActive = {},
            onSelectColor = {},
            onSelectSearchType = {},
            onApplyFilters = {},
            onRefresh = {},
            onLoadMore = {},
            onRemoveHistoryEntry = {},
            onClearHistory = {},
            onBack = {},
            onPhotoClick = {},
            onUserClick = {},
            onCollectionClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "Search - Compact Dark")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreenDarkPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = true) { _, _ ->
        SearchScreenContent(
            state = com.example.imagefeed.android.preview.FeaturePreviewFixtures.searchDiscoveryState,
            onQueryChange = {},
            onSearchSubmit = {},
            onSetSearchActive = {},
            onSelectColor = {},
            onSelectSearchType = {},
            onApplyFilters = {},
            onRefresh = {},
            onLoadMore = {},
            onRemoveHistoryEntry = {},
            onClearHistory = {},
            onBack = {},
            onPhotoClick = {},
            onUserClick = {},
            onCollectionClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 900, heightDp = 700, name = "Search - Expanded")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreenExpandedPreview() {
    PreviewScaffold(widthDp = 900, heightDp = 700, darkTheme = false) { _, _ ->
        SearchScreenContent(
            state = com.example.imagefeed.android.preview.FeaturePreviewFixtures.searchDiscoveryState,
            onQueryChange = {},
            onSearchSubmit = {},
            onSetSearchActive = {},
            onSelectColor = {},
            onSelectSearchType = {},
            onApplyFilters = {},
            onRefresh = {},
            onLoadMore = {},
            onRemoveHistoryEntry = {},
            onClearHistory = {},
            onBack = {},
            onPhotoClick = {},
            onUserClick = {},
            onCollectionClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "Search Results - Compact Light")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SearchResultsScreenPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { _, _ ->
        SearchScreenContent(
            state = com.example.imagefeed.android.preview.FeaturePreviewFixtures.searchResultsState,
            onQueryChange = {},
            onSearchSubmit = {},
            onSetSearchActive = {},
            onSelectColor = {},
            onSelectSearchType = {},
            onApplyFilters = {},
            onRefresh = {},
            onLoadMore = {},
            onRemoveHistoryEntry = {},
            onClearHistory = {},
            onBack = {},
            onPhotoClick = {},
            onUserClick = {},
            onCollectionClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, fontScale = 1.5f, name = "Search - Compact Large Font")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreenLargeFontPreview() {
    PreviewScaffold(widthDp = 360, heightDp = 800, darkTheme = false) { _, _ ->
        SearchScreenContent(
            state =
                com.example.imagefeed.android.preview.FeaturePreviewFixtures.searchResultsState.copy(
                    activeTab = SearchTab.COLLECTIONS,
                ),
            onQueryChange = {},
            onSearchSubmit = {},
            onSetSearchActive = {},
            onSelectColor = {},
            onSelectSearchType = {},
            onApplyFilters = {},
            onRefresh = {},
            onLoadMore = {},
            onRemoveHistoryEntry = {},
            onClearHistory = {},
            onBack = {},
            onPhotoClick = {},
            onUserClick = {},
            onCollectionClick = {},
        )
    }
}
