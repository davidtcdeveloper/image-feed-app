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

    private func applyState(_ state: UnifiedSearchState) {
        setIfChanged(\.query, to: state.query)
        setIfChanged(\.isSearchActive, to: state.isSearchActive)
        setIfChanged(\.isRefreshing, to: state.isRefreshing)
        setIfChanged(\.activeTab, to: state.activeTab)
        setIfChanged(\.filters, to: state.filters)
        setIfChanged(\.photos, to: state.photos)
        setIfChanged(\.collections, to: state.collections)
        setIfChanged(\.users, to: state.users)
        setIfChanged(\.isLoading, to: state.isLoading)
        setIfChanged(\.isLoadingMore, to: state.isLoadingMore)
        setIfChanged(\.error, to: state.error?.localizedMessage)
        setIfChanged(\.searchHistory, to: state.searchHistory)
        setIfChanged(\.hasReachedEnd, to: state.hasReachedEnd)
    }

    private func handleEffect(_ effect: UnifiedSearchEffect) {
        switch effect.sealedType() {
        case .showError(let showError):
            error = showError.value.error.localizedMessage
        case .dismissKeyboard, .scrollToTop:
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

    func applyFilters(orderBy: String, color: String?, orientation: String?) {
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
