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

    @ObservationIgnored private nonisolated(unsafe) let viewModel: FeatureCollections.CollectionsFeedViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?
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

        self.observation = MviObservation(
            owner: self,
            initialRawState: viewModel.state.value,
            stateSequence: { viewModel.state.asAsyncSequence() },
            effectsSequence: { viewModel.effects.asAsyncSequence() },
            applyState: { $0.applyState($1) },
            handleEffect: { $0.handleEffect($1) })
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<CollectionsFeedViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func setCollectionsIfChanged(_ newCollections: [PhotoCollection]) {
        if collections != newCollections {
            collections = newCollections
            cachedBuckets.removeAll()
        }
    }

    private func applyState(_ state: CollectionsFeedState) {
        switch state.sealedType() {
        case .loading:
            setCollectionsIfChanged([])
            setIfChanged(\.isLoading, to: true)
            setIfChanged(\.isRefreshing, to: false)
            setIfChanged(\.error, to: nil)
            setIfChanged(\.hasReachedEnd, to: false)
        case .empty:
            setCollectionsIfChanged([])
            setIfChanged(\.isLoading, to: false)
            setIfChanged(\.isRefreshing, to: false)
            setIfChanged(\.error, to: nil)
            setIfChanged(\.hasReachedEnd, to: true)
        case .error(let errorState):
            setCollectionsIfChanged([])
            setIfChanged(\.isLoading, to: false)
            setIfChanged(\.isRefreshing, to: false)
            setIfChanged(\.error, to: errorState.value.error.localizedMessage)
            setIfChanged(\.hasReachedEnd, to: false)
        case .content(let content):
            setCollectionsIfChanged(content.value.collections)
            setIfChanged(\.isRefreshing, to: content.value.isRefreshing)
            setIfChanged(\.error, to: nil)
            switch content.value.pagination.sealedType() {
            case .idle:
                setIfChanged(\.isLoading, to: false)
                setIfChanged(\.hasReachedEnd, to: false)
            case .loading:
                setIfChanged(\.isLoading, to: true)
                setIfChanged(\.hasReachedEnd, to: false)
            case .endReached:
                setIfChanged(\.isLoading, to: false)
                setIfChanged(\.hasReachedEnd, to: true)
            }
        }
    }

    private func handleEffect(_ effect: CollectionsFeedEffect) {
        switch effect.sealedType() {
        case .showError, .scrollToTop:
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
        observation?.cancel()
        viewModel?.clear()
    }
}
