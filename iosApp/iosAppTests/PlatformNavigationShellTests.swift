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

private typealias SwiftFavoritesViewModel = iosApp.FavoritesViewModel
#elseif os(macOS)
@testable import macosApp

private typealias SwiftFavoritesViewModel = macosApp.FavoritesViewModel
#endif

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
        let feedVm = MetroHelper.shared.getFeedViewModel()
        var receivedFeedState: FeedState?
        for try await rawState in feedVm.state.asAsyncSequence() {
            if let state = rawState as? FeedState {
                receivedFeedState = state
                break
            }
        }
        XCTAssertNotNil(receivedFeedState)
        feedVm.clear()

        let searchVm = MetroHelper.shared.getUnifiedSearchViewModel()
        var receivedSearchState: UnifiedSearchState?
        for try await rawState in searchVm.state.asAsyncSequence() {
            if let state = rawState as? UnifiedSearchState {
                receivedSearchState = state
                break
            }
        }
        XCTAssertNotNil(receivedSearchState)
        searchVm.clear()
    }

    @MainActor
    func testFavoritesViewModelEffectsAsyncSequenceAndDeinitCancellation() async throws {
        var wrapper: SwiftFavoritesViewModel? = SwiftFavoritesViewModel(
            makeViewModel: { MetroHelper.shared.getFavoritesViewModel() })
        weak let weakWrapper = wrapper

        wrapper?.removeFavorite(photoId: "nonexistent-spec-114-id")

        for _ in 0..<50 {
            if wrapper?.toastBanner != nil {
                break
            }
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertNotNil(wrapper?.toastBanner)

        wrapper = nil
        await Task.yield()
        XCTAssertNil(weakWrapper)
    }

    #if os(macOS)
    func testMacOSSidebarSelectionIncludesSearch() {
        let selections: [MacOSContentView.SidebarSelection] = [.photos, .collections, .favorites, .search]
        XCTAssertEqual(Set(selections).count, 4)
    }
    #endif
}
