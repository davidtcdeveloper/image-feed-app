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
    @ObservationIgnored private nonisolated(unsafe) var stateTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var effectsTask: Task<Void, Never>?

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

        self.stateTask = Task { @MainActor [weak self] in
            do {
                for try await rawState in viewModel.state.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let state = rawState as? UserProfileState else { continue }
                    applyState(state)
                }
            } catch {}
        }

        self.effectsTask = Task { @MainActor [weak self] in
            do {
                for try await rawEffect in viewModel.effects.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let effect = rawEffect as? UserProfileEffect else { continue }
                    handleEffect(effect)
                }
            } catch {}
        }
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<UserProfileViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func applyState(_ state: UserProfileState) {
        setIfChanged(\.user, to: state.user)
        setIfChanged(\.activeTab, to: state.activeTab)
        setIfChanged(\.portfolioPhotos, to: state.portfolioPhotos)
        setIfChanged(\.likedPhotos, to: state.likedPhotos)
        setIfChanged(\.collections, to: state.collections)
        setIfChanged(\.stats, to: state.stats)
        setIfChanged(\.isLoadingContent, to: state.isLoadingContent)
        setIfChanged(\.isHeaderLoading, to: state.isHeaderLoading)
        setIfChanged(\.isLoadingStats, to: state.isLoadingStats)
        setIfChanged(\.error, to: state.error?.localizedMessage)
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
        stateTask?.cancel()
        effectsTask?.cancel()
        viewModel?.clear()
    }
}
