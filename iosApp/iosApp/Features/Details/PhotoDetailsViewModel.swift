import CoreModel
import CoreMvi
import FeatureDetails
import SwiftUI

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

    @ObservationIgnored private nonisolated(unsafe) let viewModel: FeatureDetails.PhotoDetailsViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?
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

        self.observation = MviObservation(
            owner: self,
            initialRawState: viewModel.state.value,
            stateSequence: { viewModel.state.asAsyncSequence() },
            effectsSequence: { viewModel.effects.asAsyncSequence() },
            applyState: { $0.applyState($1) },
            handleEffect: { $0.handleEffect($1) })
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<PhotoDetailsViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func applyState(_ state: PhotoDetailsState) {
        setIfChanged(\.isFavorite, to: state.isFavorite)
        switch state.content.sealedType() {
        case .loading:
            setIfChanged(\.photo, to: nil)
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isLoading, to: true)
            setIfChanged(\.error, to: nil)
        case .error(let err):
            setIfChanged(\.photo, to: nil)
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isLoading, to: false)
            setIfChanged(\.error, to: err.value.error.localizedMessage)
        case .ready(let ready):
            let readyValue = ready.value
            setIfChanged(\.photo, to: readyValue.photo)
            switch readyValue.detailsSync.sealedType() {
            case .idle:
                setIfChanged(\.isLoading, to: false)
                setIfChanged(\.error, to: nil)
            case .loading:
                setIfChanged(\.isLoading, to: true)
                setIfChanged(\.error, to: nil)
            case .failed(let failed):
                setIfChanged(\.isLoading, to: false)
                setIfChanged(\.error, to: failed.value.error.localizedMessage)
            }
            switch readyValue.stats.sealedType() {
            case .loading, .failed:
                setIfChanged(\.stats, to: nil)
            case .loaded(let statsLoaded):
                setIfChanged(\.stats, to: statsLoaded.value.stats)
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
        observation?.cancel()
        viewModel?.clear()
    }
}
