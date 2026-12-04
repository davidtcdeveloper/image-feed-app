import shared
import SwiftUI

struct AppDependencies: @unchecked Sendable {
    let makeFeedViewModel: @MainActor () -> shared.FeedViewModel
    let makeRandomPhotoViewModel: @MainActor () -> shared.RandomPhotoViewModel
    let makeCollectionsFeedViewModel: @MainActor () -> shared.CollectionsFeedViewModel
    let makeCollectionDetailViewModel: @MainActor (String) -> shared.CollectionDetailViewModel
    let makeFavoritesViewModel: @MainActor () -> shared.FavoritesViewModel
    let makeSearchViewModel: @MainActor () -> shared.UnifiedSearchViewModel
    let makePhotoDetailsViewModel: @MainActor (String) -> shared.PhotoDetailsViewModel
    let makeUserProfileViewModel: @MainActor (String) -> shared.UserProfileViewModel
    let getPhotoPreview: @MainActor (String) -> Photo?
    let previewSeeder: PreviewSeeder

    static let live = AppDependencies(
        makeFeedViewModel: { MetroHelper.shared.getFeedViewModel() },
        makeRandomPhotoViewModel: { MetroHelper.shared.getRandomPhotoViewModel() },
        makeCollectionsFeedViewModel: { MetroHelper.shared.getCollectionsFeedViewModel() },
        makeCollectionDetailViewModel: { MetroHelper.shared.getCollectionDetailViewModel(collectionId: $0) },
        makeFavoritesViewModel: { MetroHelper.shared.getFavoritesViewModel() },
        makeSearchViewModel: { MetroHelper.shared.getUnifiedSearchViewModel() },
        makePhotoDetailsViewModel: { MetroHelper.shared.getPhotoDetailsViewModel(photoId: $0) },
        makeUserProfileViewModel: { MetroHelper.shared.getUserProfileViewModel(username: $0) },
        getPhotoPreview: { MetroHelper.shared.getPhotoPreview(photoId: $0) },
        previewSeeder: PreviewSeeder(
            seedPhoto: { photo in
                MetroHelper.shared.seedPhotoPreview(photo: photo)
                MetroHelper.shared.seedUserPreview(user: photo.user)
            },
            seedCollection: { collection in
                MetroHelper.shared.seedCollectionPreview(collection: collection)
                MetroHelper.shared.seedUserPreview(user: collection.user)
            },
            seedUser: { user in
                MetroHelper.shared.seedUserPreview(user: user)
            }))
}

private struct AppDependenciesKey: EnvironmentKey {
    static let defaultValue: AppDependencies = .live
}

extension EnvironmentValues {
    var appDependencies: AppDependencies {
        get { self[AppDependenciesKey.self] }
        set { self[AppDependenciesKey.self] = newValue }
    }
}
