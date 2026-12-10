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
    @ObservationIgnored private nonisolated(unsafe) var stateTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var effectsTask: Task<Void, Never>?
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

        self.stateTask = Task { @MainActor [weak self] in
            do {
                for try await rawState in viewModel.state.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let state = rawState as? CollectionsFeedState else { continue }
                    applyState(state)
                }
            } catch {}
        }

        self.effectsTask = Task { @MainActor [weak self] in
            do {
                for try await rawEffect in viewModel.effects.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let effect = rawEffect as? CollectionsFeedEffect else { continue }
                    handleEffect(effect)
                }
            } catch {}
        }
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<CollectionsFeedViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func applyState(_ state: CollectionsFeedState) {
        if collections != state.collections {
            collections = state.collections
            cachedBuckets.removeAll()
        }
        setIfChanged(\.isLoading, to: state.isLoading)
        setIfChanged(\.isRefreshing, to: state.isRefreshing)
        setIfChanged(\.error, to: state.error?.localizedMessage)
        setIfChanged(\.hasReachedEnd, to: state.hasReachedEnd)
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
        stateTask?.cancel()
        effectsTask?.cancel()
        viewModel?.clear()
    }
}
