import CoreModel
import CoreMvi
import FeatureDetails
import SwiftUI

typealias PhotoStats = ExportedKotlinPackages.com.example.imagefeed.details.model.PhotoStats
typealias PhotoColorEngine = ExportedKotlinPackages.com.example.imagefeed.model.color.PhotoColorEngine
typealias PhotoTonalSwatch = ExportedKotlinPackages.com.example.imagefeed.model.color.PhotoTonalSwatch

@MainActor
@Observable
final class PhotoDetailsViewModel {
    var photo: Photo?
    var stats: PhotoStats?
    var isFavorite = false
    var isLoading = false
    var error: String?
    var shouldDismiss = false
    var favoriteFeedbackTrigger = 0
    var favoriteToastBanner: ToastBanner?

    private let viewModel: FeatureDetails.PhotoDetailsViewModel?
    @ObservationIgnored private nonisolated(unsafe) var stateCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var effectsCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var toastDismissTask: Task<Void, Never>?

    #if DEBUG
    init(
        previewPhoto: Photo?,
        previewStats: PhotoStats? = nil,
        isFavorite: Bool = false,
        isLoading: Bool = false,
        error: String? = nil)
    {
        self.viewModel = nil
        self.photo = previewPhoto
        self.stats = previewStats
        self.isFavorite = isFavorite
        self.isLoading = isLoading
        self.error = error
    }
    #endif

    init(makeViewModel: @escaping () -> FeatureDetails.PhotoDetailsViewModel) {
        let viewModel = makeViewModel()
        self.viewModel = viewModel

        self.stateCloseable = viewModel.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? PhotoDetailsState else { return }
                if self.photo != state.photo {
                    self.photo = state.photo
                }
                if self.stats != state.stats {
                    self.stats = state.stats
                }
                if self.isFavorite != state.isFavorite {
                    self.isFavorite = state.isFavorite
                }
                if self.isLoading != state.isLoading {
                    self.isLoading = state.isLoading
                }
                let errorMessage = state.error?.localizedMessage
                if self.error != errorMessage {
                    self.error = errorMessage
                }
            }
        }

        self.effectsCloseable = viewModel.iosEffects.watch { [weak self] rawEffect in
            MainActor.assumeIsolated {
                guard let self, let effect = rawEffect as? PhotoDetailsEffect else { return }
                self.handleEffect(effect)
            }
        }
    }

    private func handleEffect(_ effect: PhotoDetailsEffect) {
        switch effect.sealedType() {
        case .dismissScreen:
            shouldDismiss = true
        case .showFavoriteToggledSnackbar(let toggled):
            favoriteFeedbackTrigger += 1
            let banner = ToastBanner(
                message: toggled.value.isFavorite
                    ? String(localized: "Saved to bookmarks")
                    : String(localized: "Removed from bookmarks"),
                systemImage: toggled.value.isFavorite ? "bookmark.fill" : "bookmark.slash")
            showToast(banner)
        case .showErrorSnackbar(let snackbar):
            let localized = snackbar.value.error.localizedMessage
            error = localized
            if photo != nil {
                showToast(ToastBanner(message: localized, systemImage: "exclamationmark.triangle.fill"))
            }
        }
    }

    private func showToast(_ banner: ToastBanner) {
        toastDismissTask?.cancel()
        withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
            favoriteToastBanner = banner
        }
        toastDismissTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
                self?.favoriteToastBanner = nil
            }
        }
    }

    func send(_ intent: PhotoDetailsIntent) {
        viewModel?.dispatch(intent: intent)
    }

    func loadDetails() {
        viewModel?.dispatch(intent: PhotoDetailsIntent.LoadDetails.shared)
    }

    func retry() {
        viewModel?.dispatch(intent: PhotoDetailsIntent.Retry.shared)
    }

    func trackDownload(fallbackPhoto: Photo? = nil) {
        if let targetPhoto = photo ?? fallbackPhoto {
            viewModel?.dispatch(intent: PhotoDetailsIntent.TrackDownload(photo: targetPhoto))
        }
    }

    func showCopiedColorToast(hex: String) {
        showToast(
            ToastBanner(
                message: String(localized: "Copied \(hex) to clipboard"),
                systemImage: "checkmark.circle.fill"))
    }

    func toggleFavorite(fallbackPhoto: Photo? = nil) {
        viewModel?.dispatch(intent: PhotoDetailsIntent.ToggleFavorite(fallbackPhoto: fallbackPhoto))
    }

    deinit {
        toastDismissTask?.cancel()
        stateCloseable?.close()
        effectsCloseable?.close()
        viewModel?.clear()
    }
}
