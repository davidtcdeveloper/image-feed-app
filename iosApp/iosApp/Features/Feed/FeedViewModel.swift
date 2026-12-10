import CoreModel
import CoreMvi
import FeatureFeed
import SwiftUI

typealias RandomPhotoViewModel = ExportedKotlinPackages.com.example.imagefeed.presentation.random.RandomPhotoViewModel
typealias RandomPhotoState = ExportedKotlinPackages.com.example.imagefeed.presentation.random.RandomPhotoState

@MainActor
@Observable
final class FeedViewModel {
    var photos: [Photo] = []
    var topics: [Topic] = []
    var selectedTopicSlug: String = "editorial"
    var isLoading = false
    var isLoadingTopics = false
    var isRefreshing = false
    var error: String?
    var hasReachedEnd = false

    private let viewModel: FeatureFeed.FeedViewModel?
    private let makeRandomPhotoViewModel: (() -> RandomPhotoViewModel)?
    private let onSeedPhotoPreview: ((Photo) -> Void)?
    @ObservationIgnored private nonisolated(unsafe) var stateCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var effectsCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var randomPhotoCloseable: Closeable?
    @ObservationIgnored private nonisolated(unsafe) var randomPhotoViewModel: RandomPhotoViewModel?

    #if DEBUG
    init(
        previewPhotos: [Photo],
        previewTopics: [Topic] = [],
        selectedTopicSlug: String = "editorial",
        isLoading: Bool = false,
        isLoadingTopics: Bool = false,
        error: String? = nil)
    {
        self.viewModel = nil
        self.makeRandomPhotoViewModel = nil
        self.onSeedPhotoPreview = nil
        self.photos = previewPhotos
        self.topics = previewTopics
        self.selectedTopicSlug = selectedTopicSlug
        self.isLoading = isLoading
        self.isLoadingTopics = isLoadingTopics
        self.error = error
    }
    #endif

    init(
        makeFeedViewModel: @escaping () -> FeatureFeed.FeedViewModel,
        makeRandomPhotoViewModel: @escaping () -> RandomPhotoViewModel,
        onSeedPhotoPreview: @escaping (Photo) -> Void)
    {
        let viewModel = makeFeedViewModel()
        self.viewModel = viewModel
        self.makeRandomPhotoViewModel = makeRandomPhotoViewModel
        self.onSeedPhotoPreview = onSeedPhotoPreview

        self.stateCloseable = viewModel.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? FeedState else { return }
                if self.photos != state.photos {
                    self.photos = state.photos
                }
                if self.topics != state.topics {
                    self.topics = state.topics
                }
                if self.selectedTopicSlug != state.selectedTopicSlug {
                    self.selectedTopicSlug = state.selectedTopicSlug
                }
                if self.isLoading != state.isLoading {
                    self.isLoading = state.isLoading
                }
                if self.isLoadingTopics != state.isLoadingTopics {
                    self.isLoadingTopics = state.isLoadingTopics
                }
                if self.isRefreshing != state.isRefreshing {
                    self.isRefreshing = state.isRefreshing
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
                guard let self, let effect = rawEffect as? FeedEffect else { return }
                self.handleEffect(effect)
            }
        }
    }

    private func handleEffect(_ effect: FeedEffect) {
        switch effect.sealedType() {
        case .showToast(let toast):
            error = toast.value.error.localizedMessage
        case .scrollToTop:
            break
        }
    }

    func selectTopic(slug: String) {
        if let viewModel {
            viewModel.dispatch(intent: FeedIntent.SelectTopic(slug: slug))
        } else {
            #if DEBUG
            guard selectedTopicSlug != slug else { return }
            selectedTopicSlug = slug
            if photos.count > 3 {
                photos = Array(photos.dropFirst(3)) + Array(photos.prefix(3))
            }
            #endif
        }
    }

    func loadNextPage() {
        viewModel?.dispatch(intent: FeedIntent.LoadNextPage.shared)
    }

    func refresh() {
        viewModel?.dispatch(intent: FeedIntent.Refresh.shared)
    }

    func trackDownload(photo: Photo) {
        viewModel?.dispatch(intent: FeedIntent.TrackDownload(photo: photo))
    }

    func fetchRandomPhotoId(completion: @escaping (String?) -> Void) {
        randomPhotoCloseable?.close()
        randomPhotoCloseable = nil
        randomPhotoViewModel?.clear()
        randomPhotoViewModel = nil

        guard let makeRandomPhotoViewModel else {
            completion(nil)
            return
        }
        let randomVm = makeRandomPhotoViewModel()
        randomPhotoViewModel = randomVm

        randomPhotoCloseable = randomVm.iosState.watch { [weak self] rawState in
            MainActor.assumeIsolated {
                guard let self, let state = rawState as? RandomPhotoState else { return }
                if let photo = state.photo {
                    self.onSeedPhotoPreview?(photo)
                    completion(photo.id)
                    self.randomPhotoCloseable?.close()
                    self.randomPhotoCloseable = nil
                    self.randomPhotoViewModel?.clear()
                    self.randomPhotoViewModel = nil
                } else if let error = state.error {
                    print("Failed to load random photo on shake: \(error)")
                    completion(nil)
                    self.randomPhotoCloseable?.close()
                    self.randomPhotoCloseable = nil
                    self.randomPhotoViewModel?.clear()
                    self.randomPhotoViewModel = nil
                }
            }
        }
    }

    deinit {
        stateCloseable?.close()
        effectsCloseable?.close()
        viewModel?.clear()
        randomPhotoCloseable?.close()
        randomPhotoViewModel?.clear()
    }
}
