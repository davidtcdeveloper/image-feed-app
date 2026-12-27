import CoreModel
import CoreMvi
import FeatureFavorites
import SwiftUI

@MainActor
@Observable
final class FavoritesViewModel {
    var photos: [Photo] = []
    var isLoading = true
    var toastBanner: ToastBanner?

    @ObservationIgnored private nonisolated(unsafe) let viewModel: FeatureFavorites.FavoritesViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?
    @ObservationIgnored private nonisolated(unsafe) var toastDismissTask: Task<Void, Never>?

    #if DEBUG
    init(
        previewPhotos: [Photo],
        isLoading: Bool = false,
        toastBanner: ToastBanner? = nil)
    {
        self.viewModel = nil
        self.photos = previewPhotos
        self.isLoading = isLoading
        self.toastBanner = toastBanner
    }
    #endif

    init(makeViewModel: @escaping () -> FeatureFavorites.FavoritesViewModel) {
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
        _ keyPath: ReferenceWritableKeyPath<FavoritesViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func applyState(_ state: FavoritesState) {
        switch state.sealedType() {
        case .loading:
            setIfChanged(\.photos, to: [])
            setIfChanged(\.isLoading, to: true)
        case .empty:
            setIfChanged(\.photos, to: [])
            setIfChanged(\.isLoading, to: false)
        case .content(let content):
            setIfChanged(\.photos, to: content.value.photos)
            setIfChanged(\.isLoading, to: false)
        }
    }

    private func handleEffect(_ effect: FavoritesEffect) {
        switch effect.sealedType() {
        case .showFavoriteRemovedSnackbar:
            showToast(ToastBanner(
                message: String(localized: "Removed from bookmarks"),
                systemImage: "bookmark.slash"))
        case .showErrorSnackbar(let snackbar):
            showToast(ToastBanner(
                message: snackbar.value.error.localizedMessage,
                systemImage: "exclamationmark.triangle.fill"))
        }
    }

    private func showToast(_ banner: ToastBanner) {
        toastDismissTask?.cancel()
        withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
            toastBanner = banner
        }
        toastDismissTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
                self?.toastBanner = nil
            }
        }
    }

    func removeFavorite(photoId: String) {
        viewModel?.dispatch(intent: FavoritesIntent.RemoveFavorite(photoId: photoId))
    }

    deinit {
        toastDismissTask?.cancel()
        observation?.cancel()
        viewModel?.clear()
    }
}
