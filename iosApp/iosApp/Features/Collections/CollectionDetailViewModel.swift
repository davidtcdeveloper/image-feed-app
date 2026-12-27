import CoreModel
import CoreMvi
import FeatureCollections
import SwiftUI

@MainActor
@Observable
final class CollectionDetailViewModel {
    var collection: PhotoCollection?
    var photos: [Photo] = []
    var related: [PhotoCollection] = []
    var isLoadingPhotos = false
    var isHeaderLoading = false
    var isRefreshing = false
    var headerError: String?
    var photosError: String?
    var hasReachedEnd = false

    @ObservationIgnored private nonisolated(unsafe) let viewModel: SharedCollectionDetailViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?

    #if DEBUG
    init(
        previewCollection: PhotoCollection?,
        previewPhotos: [Photo] = [],
        previewRelated: [PhotoCollection] = [],
        isLoadingPhotos: Bool = false,
        isHeaderLoading: Bool = false,
        isRefreshing: Bool = false,
        headerError: String? = nil,
        photosError: String? = nil,
        error: String? = nil)
    {
        self.viewModel = nil
        self.collection = previewCollection
        self.photos = previewPhotos
        self.related = previewRelated
        self.isLoadingPhotos = isLoadingPhotos
        self.isHeaderLoading = isHeaderLoading
        self.isRefreshing = isRefreshing
        self.headerError = headerError ?? error
        self.photosError = photosError
    }
    #endif

    init(makeViewModel: @escaping () -> SharedCollectionDetailViewModel) {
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
        _ keyPath: ReferenceWritableKeyPath<CollectionDetailViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func applyState(_ state: CollectionDetailState) {
        setIfChanged(\.isRefreshing, to: state.isRefreshing)

        switch state.header.sealedType() {
        case .loading:
            setIfChanged(\.collection, to: nil)
            setIfChanged(\.related, to: [])
            setIfChanged(\.isHeaderLoading, to: true)
            setIfChanged(\.headerError, to: nil)
        case .loaded(let loaded):
            setIfChanged(\.collection, to: loaded.value.collection)
            setIfChanged(\.related, to: loaded.value.related)
            setIfChanged(\.isHeaderLoading, to: loaded.value.isLoadingRelated)
            setIfChanged(\.headerError, to: nil)
        case .error(let headerErr):
            setIfChanged(\.collection, to: nil)
            setIfChanged(\.related, to: [])
            setIfChanged(\.isHeaderLoading, to: false)
            setIfChanged(\.headerError, to: headerErr.value.error.localizedMessage)
        }

        switch state.photos.sealedType() {
        case .loading:
            setIfChanged(\.photos, to: [])
            setIfChanged(\.isLoadingPhotos, to: true)
            setIfChanged(\.photosError, to: nil)
            setIfChanged(\.hasReachedEnd, to: false)
        case .empty:
            setIfChanged(\.photos, to: [])
            setIfChanged(\.isLoadingPhotos, to: false)
            setIfChanged(\.photosError, to: nil)
            setIfChanged(\.hasReachedEnd, to: true)
        case .error(let photosErr):
            setIfChanged(\.photos, to: [])
            setIfChanged(\.isLoadingPhotos, to: false)
            setIfChanged(\.photosError, to: photosErr.value.error.localizedMessage)
            setIfChanged(\.hasReachedEnd, to: false)
        case .content(let content):
            setIfChanged(\.photos, to: content.value.photos)
            setIfChanged(\.photosError, to: nil)
            switch content.value.pagination.sealedType() {
            case .idle:
                setIfChanged(\.isLoadingPhotos, to: false)
                setIfChanged(\.hasReachedEnd, to: false)
            case .loading:
                setIfChanged(\.isLoadingPhotos, to: true)
                setIfChanged(\.hasReachedEnd, to: false)
            case .endReached:
                setIfChanged(\.isLoadingPhotos, to: false)
                setIfChanged(\.hasReachedEnd, to: true)
            }
        }
    }

    private func handleEffect(_ effect: CollectionDetailEffect) {
        switch effect.sealedType() {
        case .showError, .navigateBack:
            break
        }
    }

    func retryHeader() {
        viewModel?.dispatch(intent: CollectionDetailIntent.LoadCollection.shared)
    }

    func loadNextPhotosPage() {
        viewModel?.dispatch(intent: CollectionDetailIntent.LoadNextPage.shared)
    }

    func refresh() {
        viewModel?.dispatch(intent: CollectionDetailIntent.Refresh.shared)
    }

    func trackDownload(photo: Photo) {
        viewModel?.dispatch(intent: CollectionDetailIntent.TrackDownload(photo: photo))
    }

    deinit {
        observation?.cancel()
        viewModel?.clear()
    }
}
