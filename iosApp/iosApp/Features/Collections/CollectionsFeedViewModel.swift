import CoreModel
import CoreMvi
import FeatureCollections
import SwiftUI

@MainActor
@Observable
final class CollectionsFeedViewModel {
    var collections: [PhotoCollection] = []
    var isLoading = false
    var isRefreshing = false
    var error: String?
    var hasReachedEnd = false

    private let viewModel: FeatureCollections.CollectionsFeedViewModel?
    @ObservationIgnored private nonisolated(unsafe) var stateCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var effectsCloseable: Closeable?
    @ObservationIgnored private var cachedBuckets: [Int: [[AdaptiveLayoutHelper.IndexedItem<PhotoCollection>]]] = [:]

    #if DEBUG
    init(
        previewCollections: [PhotoCollection],
        isLoading: Bool = false,
        error: String? = nil)
    {
        self.viewModel = nil
        self.collections = previewCollections
        self.isLoading = isLoading
        self.error = error
    }
    #endif

    init(makeViewModel: @escaping () -> FeatureCollections.CollectionsFeedViewModel) {
        let viewModel = makeViewModel()
        self.viewModel = viewModel

        self.stateCloseable = viewModel.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? CollectionsFeedState else { return }
                if self.collections != state.collections {
                    self.collections = state.collections
                    self.cachedBuckets.removeAll()
                }
                if self.isLoading != state.isLoading {
                    self.isLoading = state.isLoading
                }
                if self.isRefreshing != state.isRefreshing {
                    self.isRefreshing = state.isRefreshing
                }
                let errorMessage = state.error?.localizedMessage
                if self.error != errorMessage {
                    self.error = errorMessage
                }
                if self.hasReachedEnd != state.hasReachedEnd {
                    self.hasReachedEnd = state.hasReachedEnd
                }
            }
        }

        self.effectsCloseable = viewModel.iosEffects.watch { [weak self] rawEffect in
            MainActor.assumeIsolated {
                guard let self, let effect = rawEffect as? CollectionsFeedEffect else { return }
                self.handleEffect(effect)
            }
        }
    }

    private func handleEffect(_ effect: CollectionsFeedEffect) {
        switch effect.sealedType() {
        case .showError(let showError):
            error = showError.value.error.localizedMessage
        case .scrollToTop:
            break
        }
    }

    func loadNextPage() {
        viewModel?.dispatch(intent: CollectionsFeedIntent.LoadNextPage.shared)
    }

    func refresh() {
        viewModel?.dispatch(intent: CollectionsFeedIntent.Refresh.shared)
    }

    func columnItems(for columnIndex: Int, totalColumns: Int) -> [AdaptiveLayoutHelper.IndexedItem<PhotoCollection>] {
        guard totalColumns > 0 else { return [] }
        if let buckets = cachedBuckets[totalColumns], columnIndex < buckets.count {
            return buckets[columnIndex]
        }
        let buckets = AdaptiveLayoutHelper.partitionCollectionsIntoColumns(from: collections, totalColumns: totalColumns)
        cachedBuckets[totalColumns] = buckets
        return columnIndex < buckets.count ? buckets[columnIndex] : []
    }

    deinit {
        stateCloseable?.close()
        effectsCloseable?.close()
        viewModel?.clear()
    }
}
