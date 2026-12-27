import CoreModel
import CoreMvi
import FeatureCollections
import FeatureDetails
import FeatureFavorites
import FeatureFeed
import FeatureProfile
import FeatureSearch
import Shared
import SwiftUI
import XCTest
#if os(iOS)
@testable import iosApp

private typealias SwiftFeedViewModel = iosApp.FeedViewModel
private typealias SwiftSearchViewModel = iosApp.SearchViewModel
#elseif os(macOS)
@testable import macosApp

private typealias SwiftFeedViewModel = macosApp.FeedViewModel
private typealias SwiftSearchViewModel = macosApp.SearchViewModel
#endif

private struct UncheckedSendable<Value>: @unchecked Sendable {
    let value: Value
}

@MainActor
final class PlatformNavigationShellTests: XCTestCase {
    func testAppRootTabFourDestinationParity() {
        XCTAssertEqual(AppRootTab.allCases, [.photos, .collections, .favorites, .search])
        XCTAssertEqual(AppRootTab.photos.rawValue, 0)
        XCTAssertEqual(AppRootTab.collections.rawValue, 1)
        XCTAssertEqual(AppRootTab.favorites.rawValue, 2)
        XCTAssertEqual(AppRootTab.search.rawValue, 3)
        XCTAssertEqual(AppRootTab.search.systemImage, "magnifyingglass")
    }

    func testUnifiedAppRouteEqualityAndSourceIDs() {
        let photoRoute = AppRoute.photo(id: "p1")
        let collectionRoute = AppRoute.collection(id: "c1")
        let userRoute = AppRoute.user(username: "clara")
        let searchRoute = AppRoute.search(query: "alpine")

        let routes: Set<AppRoute> = [photoRoute, collectionRoute, userRoute, searchRoute, .photo(id: "p1")]
        XCTAssertEqual(routes.count, 4)
        XCTAssertEqual(AppNavigationDefaults.photoSourceID("p1"), "photo-p1")
        XCTAssertEqual(AppNavigationDefaults.userSourceID("clara"), "user-clara")
        XCTAssertEqual(AppNavigationDefaults.zoomTransitionCornerRadius, 12)
    }

    func testNavigationPreviewSeederPopulatesMetroCache() {
        let photo = UIPreviewFixtures.samplePhoto
        let collection = UIPreviewFixtures.sampleCollections[0]

        NavigationPreviewSeeder.seedPhoto(photo)
        NavigationPreviewSeeder.seedCollection(collection)

        XCTAssertEqual(MetroHelper.shared.getPhotoPreview(photoId: photo.id)?.id, photo.id)
        XCTAssertEqual(MetroHelper.shared.getUserPreview(username: photo.user.username)?.username, photo.user.username)
        XCTAssertEqual(MetroHelper.shared.getCollectionPreview(collectionId: collection.id)?.id, collection.id)
    }

    func testCapsuleScrollCoordinatorMinimizesAndExpands() {
        let coordinator = CapsuleScrollCoordinator()
        XCTAssertFalse(coordinator.isMinimized)

        // Scrolling down past the threshold minimizes the legacy floating capsule
        coordinator.handleScroll(offset: -10)
        coordinator.handleScroll(offset: -60)
        XCTAssertTrue(coordinator.isMinimized)

        // Scrolling back up expands it
        coordinator.handleScroll(offset: -30)
        XCTAssertFalse(coordinator.isMinimized)

        // Explicit expand resets minimized state
        coordinator.handleScroll(offset: -90)
        XCTAssertTrue(coordinator.isMinimized)
        coordinator.expand()
        XCTAssertFalse(coordinator.isMinimized)
    }

    @MainActor
    func testSwiftExportViewModelStateAsyncSequenceCastsToConcreteState() async throws {
        let searchVm = MetroHelper.shared.getUnifiedSearchViewModel()
        var receivedSearchState: UnifiedSearchState?
        for try await rawState in searchVm.state.asAsyncSequence() {
            if let state = rawState as? UnifiedSearchState {
                receivedSearchState = state
                break
            }
        }
        XCTAssertNotNil(receivedSearchState)
        XCTAssertEqual(receivedSearchState?.filters.orderBy, .RELEVANT)
        XCTAssertEqual(receivedSearchState?.filters.color, .ANY)
        XCTAssertEqual(receivedSearchState?.filters.orientation, .ANY)
        if case .idle = receivedSearchState?.photos.sealedType() {} else {
            XCTFail("Expected initial photos tab state to be .idle")
        }
        searchVm.clear()
    }

    @MainActor
    func testMviObservationHydratesSynchronouslyAndExitsOnDeinit() async throws {
        @MainActor
        final class TestOwner {
            var appliedStates: [String] = []
            var handledEffects: [String] = []
            var observation: MviObservation?
        }

        let (stateStream, stateContinuation) = AsyncStream<String>.makeStream()
        let (effectStream, effectContinuation) = AsyncStream<String>.makeStream()

        var owner: TestOwner? = TestOwner()
        weak let weakOwner = owner

        owner?.observation = try MviObservation(
            owner: XCTUnwrap(owner),
            initialRawState: "initial-sync",
            stateSequence: { stateStream },
            effectsSequence: { effectStream },
            applyState: { owner, state in owner.appliedStates.append(state) },
            handleEffect: { owner, effect in owner.handledEffects.append(effect) })

        // Synchronous initial hydration must happen immediately in init before any Task yield.
        XCTAssertEqual(owner?.appliedStates, ["initial-sync"])

        stateContinuation.yield("updated")
        effectContinuation.yield("toast")
        for _ in 0..<50 {
            if owner?.appliedStates.count == 2, owner?.handledEffects.count == 1 {
                break
            }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertEqual(owner?.appliedStates, ["initial-sync", "updated"])
        XCTAssertEqual(owner?.handledEffects, ["toast"])

        owner = nil
        await Task.yield()
        XCTAssertNil(weakOwner)

        stateContinuation.finish()
        effectContinuation.finish()
    }

    @MainActor
    func testSearchViewModelHydratesInitialStateSynchronously() {
        let wrapper = SwiftSearchViewModel(
            initialQuery: "alpine",
            makeViewModel: { MetroHelper.shared.getUnifiedSearchViewModel() })
        XCTAssertEqual(wrapper.query, "alpine")
        XCTAssertEqual(wrapper.activeTab, .PHOTOS)
        XCTAssertEqual(wrapper.filters.orderBy, .RELEVANT)
        XCTAssertEqual(wrapper.filters.color, .ANY)
        XCTAssertEqual(wrapper.filters.orientation, .ANY)
        XCTAssertEqual(SearchColorFilter.allCases.count, 12)
        XCTAssertEqual(SearchOrientationFilter.allCases.count, 3)
        XCTAssertEqual(SearchOrderBy.allCases.count, 2)
    }

    @MainActor
    func testFeedViewModelFetchRandomPhotoIdGuaranteesCompletionOnAllExitPaths() async throws {
        // 1. Nil factory path calls completion(nil) once synchronously.
        let previewVm = SwiftFeedViewModel(previewPhotos: [])
        var nilFactoryResults: [String?] = []
        previewVm.fetchRandomPhotoId { nilFactoryResults.append($0) }
        XCTAssertEqual(nilFactoryResults.count, 1)
        XCTAssertNil(nilFactoryResults[0])

        // 2. Empty stream completion invokes completion(nil) once.
        let (emptyStream, emptyContinuation) = AsyncStream<RandomPhotoState>.makeStream()
        emptyContinuation.finish()
        var emptyResults: [String?] = []
        let emptyTask = previewVm.observeRandomPhotoState(emptyStream) { emptyResults.append($0) }
        await emptyTask.value
        XCTAssertEqual(emptyResults.count, 1)
        XCTAssertNil(emptyResults[0])

        // 3. Cancellation invokes completion(nil) once.
        let (cancelStream, cancelContinuation) = AsyncStream<RandomPhotoState>.makeStream()
        var cancelResults: [String?] = []
        let cancelTask = previewVm.observeRandomPhotoState(cancelStream) { cancelResults.append($0) }
        cancelTask.cancel()
        cancelContinuation.finish()
        await cancelTask.value
        XCTAssertEqual(cancelResults.count, 1)
        XCTAssertNil(cancelResults[0])

        // 4. Owner deallocation exits loop immediately, invokes completion(nil) once, and releases owner.
        var tempVm: SwiftFeedViewModel? = SwiftFeedViewModel(previewPhotos: [])
        weak let weakVm = tempVm
        let (deallocStream, deallocContinuation) = AsyncStream<RandomPhotoState>.makeStream()
        var deallocResults: [String?] = []
        let deallocTask = try XCTUnwrap(tempVm?.observeRandomPhotoState(deallocStream) { deallocResults.append($0) })
        tempVm = nil
        await Task.yield()
        XCTAssertNil(weakVm)
        deallocContinuation.finish()
        await deallocTask.value
        XCTAssertEqual(deallocResults.count, 1)
        XCTAssertNil(deallocResults[0])

        // 5. Photo emission invokes completion(photo.id) once.
        let samplePhoto = UIPreviewFixtures.samplePhoto
        let (photoStream, photoContinuation) = AsyncStream<UncheckedSendable<RandomPhotoState>>.makeStream()
        photoContinuation.yield(UncheckedSendable(value: RandomPhotoState.Loaded(photo: samplePhoto)))
        photoContinuation.finish()
        var photoResults: [String?] = []
        let photoTask = previewVm.observeRandomPhotoState(photoStream.map(\.value)) { photoResults.append($0) }
        await photoTask.value
        XCTAssertEqual(photoResults, [samplePhoto.id])

        // 6. Idle and loading states are skipped until .loaded emits photo.id once.
        let (loadingStream, loadingContinuation) = AsyncStream<UncheckedSendable<RandomPhotoState>>.makeStream()
        loadingContinuation.yield(UncheckedSendable(value: RandomPhotoState.Idle.shared))
        loadingContinuation.yield(UncheckedSendable(value: RandomPhotoState.Loading.shared))
        loadingContinuation.yield(UncheckedSendable(value: RandomPhotoState.Loaded(photo: samplePhoto)))
        loadingContinuation.finish()
        var loadingResults: [String?] = []
        let loadingTask = previewVm.observeRandomPhotoState(loadingStream.map(\.value)) { loadingResults.append($0) }
        await loadingTask.value
        XCTAssertEqual(loadingResults, [samplePhoto.id])

        // 7. Error emission invokes completion(nil) once.
        let (errorStream, errorContinuation) = AsyncStream<RandomPhotoState>.makeStream()
        nonisolated(unsafe) let errorState = RandomPhotoState.Error(error: AppError.Network.shared)
        errorContinuation.yield(errorState)
        errorContinuation.finish()
        var errorResults: [String?] = []
        let errorTask = previewVm.observeRandomPhotoState(errorStream) { errorResults.append($0) }
        await errorTask.value
        XCTAssertEqual(errorResults.count, 1)
        XCTAssertNil(errorResults[0])
    }

    #if os(macOS)
    func testMacOSSidebarSelectionIncludesSearch() {
        let selections: [MacOSContentView.SidebarSelection] = [.photos, .collections, .favorites, .search]
        XCTAssertEqual(Set(selections).count, 4)
    }
    #endif
}
