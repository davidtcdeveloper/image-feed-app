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
    @ObservationIgnored private nonisolated(unsafe) var stateCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var effectsCloseable: Closeable?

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

        self.stateCloseable = viewModel.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? CollectionDetailState else { return }
                if self.collection != state.collection {
                    self.collection = state.collection
                }
                if self.photos != state.photos {
                    self.photos = state.photos
                }
                if self.related != state.related {
                    self.related = state.related
                }
                if self.isLoadingPhotos != state.isLoadingPhotos {
                    self.isLoadingPhotos = state.isLoadingPhotos
                }
                if self.isHeaderLoading != state.isHeaderLoading {
                    self.isHeaderLoading = state.isHeaderLoading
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
                guard let self, let effect = rawEffect as? CollectionDetailEffect else { return }
                self.handleEffect(effect)
            }
        }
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
        stateCloseable?.close()
        effectsCloseable?.close()
        viewModel?.clear()
    }
}
