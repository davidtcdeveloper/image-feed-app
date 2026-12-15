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
    @ObservationIgnored private nonisolated(unsafe) var observation: MviObservation?
    @ObservationIgnored private nonisolated(unsafe) var randomPhotoTask: Task<Void, Never>?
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

        self.observation = MviObservation(
            owner: self,
            initialRawState: viewModel.state.value,
            stateSequence: { viewModel.state.asAsyncSequence() },
            effectsSequence: { viewModel.effects.asAsyncSequence() },
            applyState: { $0.applyState($1) },
            handleEffect: { $0.handleEffect($1) })
    }

    private func setIfChanged<Value: Equatable>(
        _ keyPath: ReferenceWritableKeyPath<FeedViewModel, Value>,
        to value: Value)
    {
        if self[keyPath: keyPath] != value {
            self[keyPath: keyPath] = value
        }
    }

    private func applyState(_ state: FeedState) {
        setIfChanged(\.photos, to: state.photos)
        setIfChanged(\.topics, to: state.topics)
        setIfChanged(\.selectedTopicSlug, to: state.selectedTopicSlug)
        setIfChanged(\.isLoading, to: state.isLoading)
        setIfChanged(\.isLoadingTopics, to: state.isLoadingTopics)
        setIfChanged(\.isRefreshing, to: state.isRefreshing)
        setIfChanged(\.error, to: state.error?.localizedMessage)
        setIfChanged(\.hasReachedEnd, to: state.hasReachedEnd)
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
        randomPhotoTask?.cancel()
        randomPhotoTask = nil
        randomPhotoViewModel?.clear()
        randomPhotoViewModel = nil

        guard let makeRandomPhotoViewModel else {
            completion(nil)
            return
        }
        let randomVm = makeRandomPhotoViewModel()
        randomPhotoViewModel = randomVm

        randomPhotoTask = observeRandomPhotoState(
            randomVm.state.asAsyncSequence(),
            onCleanup: { [weak self] in
                if let self, randomPhotoViewModel === randomVm {
                    randomPhotoTask = nil
                    randomPhotoViewModel?.clear()
                    randomPhotoViewModel = nil
                } else {
                    randomVm.clear()
                }
            },
            completion: completion)
    }

    func observeRandomPhotoState(
        _ sequence: some AsyncSequence,
        onCleanup: @escaping @MainActor () -> Void = {},
        completion: @escaping (String?) -> Void) -> Task<Void, Never>
    {
        Task { @MainActor [weak self] in
            var didComplete = false
            defer {
                if !didComplete {
                    didComplete = true
                    completion(nil)
                }
                onCleanup()
            }

            do {
                for try await rawState in sequence {
                    guard !Task.isCancelled, let self else { break }
                    guard let state = rawState as? RandomPhotoState else {
                        assertionFailure("Expected RandomPhotoState, got \(type(of: rawState))")
                        continue
                    }
                    if let photo = state.photo {
                        onSeedPhotoPreview?(photo)
                        didComplete = true
                        completion(photo.id)
                        break
                    } else if let error = state.error {
                        print("Failed to load random photo on shake: \(error)")
                        didComplete = true
                        completion(nil)
                        break
                    }
                }
            } catch {}
        }
    }

    deinit {
        observation?.cancel()
        viewModel?.clear()
        randomPhotoTask?.cancel()
        randomPhotoViewModel?.clear()
    }
}
