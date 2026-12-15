import CoreModel
import CoreMvi
import FeatureCollections
import SwiftUI

typealias SharedCollectionDetailViewModel = ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailViewModel
private typealias CollectionDetailState = ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailState
private typealias CollectionDetailEffect = ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailEffect
private typealias CollectionDetailIntent = ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailIntent

@MainActor
@Observable
final class CollectionDetailViewModel {
    var collection: PhotoCollection?
    var photos: [Photo] = []
    var related: [PhotoCollection] = []
    var isLoadingPhotos = false
    var isHeaderLoading = false
    var error: String?
    var hasReachedEnd = false

    private let viewModel: SharedCollectionDetailViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?

    #if DEBUG
    init(
        previewCollection: PhotoCollection?,
        previewPhotos: [Photo] = [],
        previewRelated: [PhotoCollection] = [],
        isLoadingPhotos: Bool = false,
        isHeaderLoading: Bool = false,
        error: String? = nil)
    {
        self.viewModel = nil
        self.collection = previewCollection
        self.photos = previewPhotos
        self.related = previewRelated
        self.isLoadingPhotos = isLoadingPhotos
        self.isHeaderLoading = isHeaderLoading
        self.error = error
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
        setIfChanged(\.collection, to: state.collection)
        setIfChanged(\.photos, to: state.photos)
        setIfChanged(\.related, to: state.related)
        setIfChanged(\.isLoadingPhotos, to: state.isLoadingPhotos)
        setIfChanged(\.isHeaderLoading, to: state.isHeaderLoading)
        setIfChanged(\.error, to: state.error?.localizedMessage)
        setIfChanged(\.hasReachedEnd, to: state.hasReachedEnd)
    }

    private func handleEffect(_ effect: CollectionDetailEffect) {
        switch effect.sealedType() {
        case .showError(let showError):
            error = showError.value.error.localizedMessage
        case .navigateBack:
            break
        }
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
