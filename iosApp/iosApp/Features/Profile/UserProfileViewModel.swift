import CoreModel
import CoreMvi
import FeatureProfile
import SwiftUI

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

    @ObservationIgnored private nonisolated(unsafe) let viewModel: FeatureProfile.UserProfileViewModel?
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?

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

        self.observation = MviObservation(
            owner: self,
            initialRawState: viewModel.state.value,
            stateSequence: { viewModel.state.asAsyncSequence() },
            effectsSequence: { viewModel.effects.asAsyncSequence() },
            applyState: { $0.applyState($1) },
            handleEffect: { $0.handleEffect($1) })
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<UserProfileViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private struct TabStatus {
        let isLoading: Bool
        let error: String?
    }

    private func isPaginationLoading(_ pagination: PaginationState) -> Bool {
        switch pagination.sealedType() {
        case .idle, .endReached:
            false
        case .loading:
            true
        }
    }

    private func unpackPhotosTab(
        _ tabState: ProfilePhotosTabState,
        keyPath: ReferenceWritableKeyPath<UserProfileViewModel, [Photo]>) -> TabStatus
    {
        switch tabState.sealedType() {
        case .idle, .empty:
            setIfChanged(keyPath, to: [])
            return TabStatus(isLoading: false, error: nil)
        case .loading:
            setIfChanged(keyPath, to: [])
            return TabStatus(isLoading: true, error: nil)
        case .error(let errorState):
            setIfChanged(keyPath, to: [])
            return TabStatus(isLoading: false, error: errorState.value.error.localizedMessage)
        case .loaded(let loaded):
            setIfChanged(keyPath, to: loaded.value.photos)
            return TabStatus(isLoading: isPaginationLoading(loaded.value.pagination), error: nil)
        }
    }

    private func unpackCollectionsTab(_ tabState: ProfileCollectionsTabState) -> TabStatus {
        switch tabState.sealedType() {
        case .idle, .empty:
            setIfChanged(\.collections, to: [])
            return TabStatus(isLoading: false, error: nil)
        case .loading:
            setIfChanged(\.collections, to: [])
            return TabStatus(isLoading: true, error: nil)
        case .error(let errorState):
            setIfChanged(\.collections, to: [])
            return TabStatus(isLoading: false, error: errorState.value.error.localizedMessage)
        case .loaded(let loaded):
            setIfChanged(\.collections, to: loaded.value.collections)
            return TabStatus(isLoading: isPaginationLoading(loaded.value.pagination), error: nil)
        }
    }

    private func unpackInsightsTab(_ tabState: ProfileInsightsState) -> TabStatus {
        switch tabState.sealedType() {
        case .idle:
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isLoadingStats, to: false)
            return TabStatus(isLoading: false, error: nil)
        case .loading:
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isLoadingStats, to: true)
            return TabStatus(isLoading: true, error: nil)
        case .loaded(let loaded):
            setIfChanged(\.stats, to: loaded.value.stats)
            setIfChanged(\.isLoadingStats, to: false)
            return TabStatus(isLoading: false, error: nil)
        case .error(let errorState):
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isLoadingStats, to: false)
            return TabStatus(isLoading: false, error: errorState.value.error.localizedMessage)
        }
    }

    private func applyState(_ state: UserProfileState) {
        switch state.sealedType() {
        case .loading:
            setIfChanged(\.user, to: nil)
            setIfChanged(\.portfolioPhotos, to: [])
            setIfChanged(\.likedPhotos, to: [])
            setIfChanged(\.collections, to: [])
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isHeaderLoading, to: true)
            setIfChanged(\.isLoadingContent, to: false)
            setIfChanged(\.isLoadingStats, to: false)
            setIfChanged(\.error, to: nil)
        case .error(let errorState):
            setIfChanged(\.user, to: nil)
            setIfChanged(\.portfolioPhotos, to: [])
            setIfChanged(\.likedPhotos, to: [])
            setIfChanged(\.collections, to: [])
            setIfChanged(\.stats, to: nil)
            setIfChanged(\.isHeaderLoading, to: false)
            setIfChanged(\.isLoadingContent, to: false)
            setIfChanged(\.isLoadingStats, to: false)
            setIfChanged(\.error, to: errorState.value.error.localizedMessage)
        case .content(let content):
            let value = content.value
            setIfChanged(\.user, to: value.user)
            setIfChanged(\.activeTab, to: value.activeTab)
            setIfChanged(\.isHeaderLoading, to: false)

            let portfolioStatus = unpackPhotosTab(value.portfolio, keyPath: \.portfolioPhotos)
            let likesStatus = unpackPhotosTab(value.likes, keyPath: \.likedPhotos)
            let collectionsStatus = unpackCollectionsTab(value.collections)
            let insightsStatus = unpackInsightsTab(value.insights)

            switch value.activeTab {
            case .PORTFOLIO:
                setIfChanged(\.isLoadingContent, to: portfolioStatus.isLoading)
                setIfChanged(\.error, to: portfolioStatus.error)
            case .LIKES:
                setIfChanged(\.isLoadingContent, to: likesStatus.isLoading)
                setIfChanged(\.error, to: likesStatus.error)
            case .COLLECTIONS:
                setIfChanged(\.isLoadingContent, to: collectionsStatus.isLoading)
                setIfChanged(\.error, to: collectionsStatus.error)
            case .INSIGHTS:
                setIfChanged(\.isLoadingContent, to: false)
                setIfChanged(\.error, to: insightsStatus.error)
            }
        }
    }

    private func handleEffect(_ effect: UserProfileEffect) {
        switch effect.sealedType() {
        case .showError, .navigateBack:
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
        observation?.cancel()
        viewModel?.clear()
    }
}
