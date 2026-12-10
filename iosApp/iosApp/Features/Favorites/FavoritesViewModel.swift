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

    private let viewModel: FeatureFavorites.FavoritesViewModel?
    @ObservationIgnored private nonisolated(unsafe) var stateTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var effectsTask: Task<Void, Never>?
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

        self.stateTask = Task { @MainActor [weak self] in
            do {
                for try await rawState in viewModel.state.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let state = rawState as? FavoritesState else { continue }
                    if photos != state.photos {
                        self.photos = state.photos
                    }
                    if isLoading != state.isLoading {
                        self.isLoading = state.isLoading
                    }
                }
            } catch {}
        }

        self.effectsTask = Task { @MainActor [weak self] in
            do {
                for try await rawEffect in viewModel.effects.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let effect = rawEffect as? FavoritesEffect else { continue }
                    handleEffect(effect)
                }
            } catch {}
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
        stateTask?.cancel()
        effectsTask?.cancel()
        viewModel?.clear()
    }
}
