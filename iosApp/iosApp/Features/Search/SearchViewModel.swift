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

    private let viewModel: FeatureSearch.UnifiedSearchViewModel?
    @ObservationIgnored private nonisolated(unsafe) var stateCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var effectsCloseable: Closeable?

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

        self.stateCloseable = viewModel.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? UnifiedSearchState else { return }
                if self.query != state.query {
                    self.query = state.query
                }
                if self.isSearchActive != state.isSearchActive {
                    self.isSearchActive = state.isSearchActive
                }
                if self.isRefreshing != state.isRefreshing {
                    self.isRefreshing = state.isRefreshing
                }
                if self.activeTab != state.activeTab {
                    self.activeTab = state.activeTab
                }
                if self.filters != state.filters {
                    self.filters = state.filters
                }
                if self.photos != state.photos {
                    self.photos = state.photos
                }
                if self.collections != state.collections {
                    self.collections = state.collections
                }
                if self.users != state.users {
                    self.users = state.users
                }
                if self.isLoading != state.isLoading {
                    self.isLoading = state.isLoading
                }
                if self.isLoadingMore != state.isLoadingMore {
                    self.isLoadingMore = state.isLoadingMore
                }
                let errorMessage = state.error?.localizedMessage
                if self.error != errorMessage {
                    self.error = errorMessage
                }
                if self.searchHistory != state.searchHistory {
                    self.searchHistory = state.searchHistory
                }
                if self.hasReachedEnd != state.hasReachedEnd {
                    self.hasReachedEnd = state.hasReachedEnd
                }
            }
        }

        self.effectsCloseable = viewModel.iosEffects.watch { [weak self] rawEffect in
            MainActor.assumeIsolated {
                guard let self, let effect = rawEffect as? UnifiedSearchEffect else { return }
                self.handleEffect(effect)
            }
        }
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
        stateCloseable?.close()
        effectsCloseable?.close()
        viewModel?.clear()
    }
}
