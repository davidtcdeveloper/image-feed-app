import CoreModel
import CoreMvi
import FeatureSearch
import SwiftUI

@MainActor
@Observable
final class SearchViewModel {
    var query = ""
    var activeTab = SearchTab.PHOTOS
    var filters = SearchFilters()
    var photos: [Photo] = []
    var collections: [CollectionSummary] = []
    var users: [User] = []
    var isLoading = false
    var isLoadingMore = false
    var isSearchActive = false
    var isRefreshing = false
    var error: String?
    var searchHistory: [String] = []
    var hasReachedEnd = false

    @ObservationIgnored private nonisolated(unsafe) let viewModel: FeatureSearch.UnifiedSearchViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?

    #if DEBUG
    init(
        previewQuery: String = "",
        previewTab: SearchTab = .PHOTOS,
        previewPhotos: [Photo] = [],
        previewHistory: [String] = [],
        isLoading: Bool = false,
        error: String? = nil)
    {
        self.viewModel = nil
        self.query = previewQuery
        self.activeTab = previewTab
        self.photos = previewPhotos
        self.searchHistory = previewHistory
        self.isLoading = isLoading
        self.error = error
    }
    #endif

    init(initialQuery: String = "", makeViewModel: @escaping () -> FeatureSearch.UnifiedSearchViewModel) {
        self.query = initialQuery
        let viewModel = makeViewModel()
        self.viewModel = viewModel

        if !initialQuery.isEmpty {
            viewModel.dispatch(intent: UnifiedSearchIntent.UpdateQuery(query: initialQuery))
        }

        self.observation = MviObservation(
            owner: self,
            initialRawState: viewModel.state.value,
            stateSequence: { viewModel.state.asAsyncSequence() },
            effectsSequence: { viewModel.effects.asAsyncSequence() },
            applyState: { $0.applyState($1) },
            handleEffect: { $0.handleEffect($1) })
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<SearchViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private struct SearchTabMetrics {
        let isLoading: Bool
        let isLoadingMore: Bool
        let isRefreshing: Bool
        let hasReachedEnd: Bool
        let error: String?
    }

    private func unpackPagination(_ pagination: PaginationState) -> (isLoadingMore: Bool, hasReachedEnd: Bool) {
        switch pagination.sealedType() {
        case .idle:
            (false, false)
        case .loading:
            (true, false)
        case .endReached:
            (false, true)
        }
    }

    private func unpackContentMetrics(isRefreshing: Bool, pagination: PaginationState) -> SearchTabMetrics {
        let (isLoadingMore, hasReachedEnd) = unpackPagination(pagination)
        return SearchTabMetrics(
            isLoading: false,
            isLoadingMore: isLoadingMore,
            isRefreshing: isRefreshing,
            hasReachedEnd: hasReachedEnd,
            error: nil)
    }

    private func unpackPhotos(_ tabState: PhotoSearchTabState) -> SearchTabMetrics {
        switch tabState.sealedType() {
        case .idle:
            setIfChanged(\.photos, to: [])
            return SearchTabMetrics(isLoading: false, isLoadingMore: false, isRefreshing: false, hasReachedEnd: false, error: nil)
        case .loading:
            setIfChanged(\.photos, to: [])
            return SearchTabMetrics(isLoading: true, isLoadingMore: false, isRefreshing: false, hasReachedEnd: false, error: nil)
        case .empty:
            setIfChanged(\.photos, to: [])
            return SearchTabMetrics(isLoading: false, isLoadingMore: false, isRefreshing: false, hasReachedEnd: true, error: nil)
        case .error(let errorState):
            setIfChanged(\.photos, to: [])
            return SearchTabMetrics(
                isLoading: false,
                isLoadingMore: false,
                isRefreshing: false,
                hasReachedEnd: false,
                error: errorState.value.error.localizedMessage)
        case .content(let content):
            setIfChanged(\.photos, to: content.value.photos)
            return unpackContentMetrics(isRefreshing: content.value.isRefreshing, pagination: content.value.pagination)
        }
    }

    private func unpackCollections(_ tabState: CollectionSearchTabState) -> SearchTabMetrics {
        switch tabState.sealedType() {
        case .idle:
            setIfChanged(\.collections, to: [])
            return SearchTabMetrics(isLoading: false, isLoadingMore: false, isRefreshing: false, hasReachedEnd: false, error: nil)
        case .loading:
            setIfChanged(\.collections, to: [])
            return SearchTabMetrics(isLoading: true, isLoadingMore: false, isRefreshing: false, hasReachedEnd: false, error: nil)
        case .empty:
            setIfChanged(\.collections, to: [])
            return SearchTabMetrics(isLoading: false, isLoadingMore: false, isRefreshing: false, hasReachedEnd: true, error: nil)
        case .error(let errorState):
            setIfChanged(\.collections, to: [])
            return SearchTabMetrics(
                isLoading: false,
                isLoadingMore: false,
                isRefreshing: false,
                hasReachedEnd: false,
                error: errorState.value.error.localizedMessage)
        case .content(let content):
            setIfChanged(\.collections, to: content.value.collections)
            return unpackContentMetrics(isRefreshing: content.value.isRefreshing, pagination: content.value.pagination)
        }
    }

    private func unpackUsers(_ tabState: UserSearchTabState) -> SearchTabMetrics {
        switch tabState.sealedType() {
        case .idle:
            setIfChanged(\.users, to: [])
            return SearchTabMetrics(isLoading: false, isLoadingMore: false, isRefreshing: false, hasReachedEnd: false, error: nil)
        case .loading:
            setIfChanged(\.users, to: [])
            return SearchTabMetrics(isLoading: true, isLoadingMore: false, isRefreshing: false, hasReachedEnd: false, error: nil)
        case .empty:
            setIfChanged(\.users, to: [])
            return SearchTabMetrics(isLoading: false, isLoadingMore: false, isRefreshing: false, hasReachedEnd: true, error: nil)
        case .error(let errorState):
            setIfChanged(\.users, to: [])
            return SearchTabMetrics(
                isLoading: false,
                isLoadingMore: false,
                isRefreshing: false,
                hasReachedEnd: false,
                error: errorState.value.error.localizedMessage)
        case .content(let content):
            setIfChanged(\.users, to: content.value.users)
            return unpackContentMetrics(isRefreshing: content.value.isRefreshing, pagination: content.value.pagination)
        }
    }

    private func applyState(_ state: UnifiedSearchState) {
        setIfChanged(\.query, to: state.query)
        setIfChanged(\.isSearchActive, to: state.isSearchActive)
        setIfChanged(\.activeTab, to: state.activeTab)
        setIfChanged(\.filters, to: state.filters)
        setIfChanged(\.searchHistory, to: state.searchHistory)

        let photosMetrics = unpackPhotos(state.photos)
        let collectionsMetrics = unpackCollections(state.collections)
        let usersMetrics = unpackUsers(state.users)

        let activeMetrics = switch state.activeTab {
        case .PHOTOS:
            photosMetrics
        case .COLLECTIONS:
            collectionsMetrics
        case .USERS:
            usersMetrics
        }

        setIfChanged(\.isLoading, to: activeMetrics.isLoading)
        setIfChanged(\.isLoadingMore, to: activeMetrics.isLoadingMore)
        setIfChanged(\.isRefreshing, to: activeMetrics.isRefreshing)
        setIfChanged(\.hasReachedEnd, to: activeMetrics.hasReachedEnd)
        setIfChanged(\.error, to: activeMetrics.error)
    }

    private func handleEffect(_ effect: UnifiedSearchEffect) {
        switch effect.sealedType() {
        case .showError, .dismissKeyboard, .scrollToTop:
            break
        }
    }

    func updateQuery(newQuery: String) {
        viewModel?.dispatch(intent: UnifiedSearchIntent.UpdateQuery(query: newQuery))
    }

    func setSearchActive(active: Bool) {
        viewModel?.dispatch(intent: UnifiedSearchIntent.SetSearchActive(active: active))
    }

    func submitSearch(query: String) {
        viewModel?.dispatch(intent: UnifiedSearchIntent.SubmitSearch(query: query))
    }

    func refresh() {
        viewModel?.dispatch(intent: UnifiedSearchIntent.Refresh.shared)
    }

    func setTab(tab: SearchTab) {
        viewModel?.dispatch(intent: UnifiedSearchIntent.SelectSearchType(type: tab))
    }

    func applyFilters(
        orderBy: SearchOrderBy,
        color: SearchColorFilter,
        orientation: SearchOrientationFilter)
    {
        let newFilters = SearchFilters(
            orderBy: orderBy,
            color: color,
            orientation: orientation,
            contentFilter: "low")
        viewModel?.dispatch(intent: UnifiedSearchIntent.ApplyFilters(filters: newFilters))
    }

    func loadNextPage() {
        viewModel?.dispatch(intent: UnifiedSearchIntent.LoadNextPage.shared)
    }

    func removeHistoryEntry(entry: String) {
        viewModel?.dispatch(intent: UnifiedSearchIntent.RemoveHistoryEntry(entry: entry))
    }

    func clearHistory() {
        viewModel?.dispatch(intent: UnifiedSearchIntent.ClearHistory.shared)
    }

    deinit {
        observation?.cancel()
        viewModel?.clear()
    }
}
