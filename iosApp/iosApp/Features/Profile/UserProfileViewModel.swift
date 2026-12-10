import CoreModel
import CoreMvi
import FeatureProfile
import SwiftUI

typealias UserStats = ExportedKotlinPackages.com.example.imagefeed.profile.model.UserStats

@MainActor
@Observable
final class UserProfileViewModel {
    var user: User?
    var activeTab: ProfileTab = .PORTFOLIO
    var portfolioPhotos: [Photo] = []
    var likedPhotos: [Photo] = []
    var collections: [PhotoCollection] = []
    var stats: UserStats?
    var isLoadingContent = false
    var isHeaderLoading = false
    var isLoadingStats = false
    var error: String?

    private let viewModel: FeatureProfile.UserProfileViewModel?
    @ObservationIgnored private nonisolated(unsafe) var stateCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var effectsCloseable: Closeable?

    #if DEBUG
    init(
        previewUser: User?,
        previewTab: ProfileTab = .INSIGHTS,
        previewPortfolioPhotos: [Photo] = [],
        previewLikedPhotos: [Photo] = [],
        previewCollections: [PhotoCollection] = [],
        previewStats: UserStats? = nil,
        isHeaderLoading: Bool = false,
        isLoadingContent: Bool = false,
        isLoadingStats: Bool = false,
        error: String? = nil)
    {
        self.viewModel = nil
        self.user = previewUser
        self.activeTab = previewTab
        self.portfolioPhotos = previewPortfolioPhotos
        self.likedPhotos = previewLikedPhotos
        self.collections = previewCollections
        self.stats = previewStats
        self.isHeaderLoading = isHeaderLoading
        self.isLoadingContent = isLoadingContent
        self.isLoadingStats = isLoadingStats
        self.error = error
    }
    #endif

    init(makeViewModel: @escaping () -> FeatureProfile.UserProfileViewModel) {
        let viewModel = makeViewModel()
        self.viewModel = viewModel

        self.stateCloseable = viewModel.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? UserProfileState else { return }
                if self.user != state.user {
                    self.user = state.user
                }
                if self.activeTab != state.activeTab {
                    self.activeTab = state.activeTab
                }
                if self.portfolioPhotos != state.portfolioPhotos {
                    self.portfolioPhotos = state.portfolioPhotos
                }
                if self.likedPhotos != state.likedPhotos {
                    self.likedPhotos = state.likedPhotos
                }
                if self.collections != state.collections {
                    self.collections = state.collections
                }
                if self.stats != state.stats {
                    self.stats = state.stats
                }
                if self.isLoadingContent != state.isLoadingContent {
                    self.isLoadingContent = state.isLoadingContent
                }
                if self.isHeaderLoading != state.isHeaderLoading {
                    self.isHeaderLoading = state.isHeaderLoading
                }
                if self.isLoadingStats != state.isLoadingStats {
                    self.isLoadingStats = state.isLoadingStats
                }
                let errorMessage = state.error?.localizedMessage
                if self.error != errorMessage {
                    self.error = errorMessage
                }
            }
        }

        self.effectsCloseable = viewModel.iosEffects.watch { [weak self] rawEffect in
            MainActor.assumeIsolated {
                guard let self, let effect = rawEffect as? UserProfileEffect else { return }
                self.handleEffect(effect)
            }
        }
    }

    private func handleEffect(_ effect: UserProfileEffect) {
        switch effect.sealedType() {
        case .showError(let showError):
            error = showError.value.error.localizedMessage
        case .navigateBack:
            break
        }
    }

    func selectTab(tab: ProfileTab) {
        viewModel?.dispatch(intent: UserProfileIntent.SelectTab(tab: tab))
    }

    func loadNextPage() {
        viewModel?.dispatch(intent: UserProfileIntent.LoadNextPage.shared)
    }

    func refresh() {
        viewModel?.dispatch(intent: UserProfileIntent.Refresh.shared)
    }

    func trackDownload(photo: Photo) {
        viewModel?.dispatch(intent: UserProfileIntent.TrackDownload(photo: photo))
    }

    deinit {
        stateCloseable?.close()
        effectsCloseable?.close()
        viewModel?.clear()
    }
}
