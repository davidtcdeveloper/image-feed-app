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
    @ObservationIgnored private nonisolated(unsafe) var stateTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var effectsTask: Task<Void, Never>?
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

        self.stateTask = Task { @MainActor [weak self] in
            do {
                for try await rawState in viewModel.state.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let state = rawState as? FeedState else { continue }
                    applyState(state)
                }
            } catch {}
        }

        self.effectsTask = Task { @MainActor [weak self] in
            do {
                for try await rawEffect in viewModel.effects.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let effect = rawEffect as? FeedEffect else { continue }
                    handleEffect(effect)
                }
            } catch {}
        }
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

        randomPhotoTask = Task { @MainActor [weak self] in
            do {
                for try await rawState in randomVm.state.asAsyncSequence() {
                    guard !Task.isCancelled else { break }
                    guard let self, let state = rawState as? RandomPhotoState else { continue }
                    if let photo = state.photo {
                        onSeedPhotoPreview?(photo)
                        completion(photo.id)
                        randomPhotoTask?.cancel()
                        randomPhotoTask = nil
                        randomPhotoViewModel?.clear()
                        randomPhotoViewModel = nil
                        break
                    } else if let error = state.error {
                        print("Failed to load random photo on shake: \(error)")
                        completion(nil)
                        randomPhotoTask?.cancel()
                        randomPhotoTask = nil
                        randomPhotoViewModel?.clear()
                        randomPhotoViewModel = nil
                        break
                    }
                }
            } catch {}
        }
    }

    deinit {
        stateTask?.cancel()
        effectsTask?.cancel()
        viewModel?.clear()
        randomPhotoTask?.cancel()
        randomPhotoViewModel?.clear()
    }
}
