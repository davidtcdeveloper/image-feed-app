import CoreModel
import SwiftUI

enum DetachedPhotoDetailReset {
    static let notificationName = Notification.Name("com.example.imagefeed.detachedPhotoDetailReset")
    static let photoIdUserInfoKey = "photoId"

    @MainActor
    static func post(photoId: String) {
        NotificationCenter.default.post(
            name: notificationName,
            object: nil,
            userInfo: [photoIdUserInfoKey: photoId])
    }
}

struct DetachedPhotoDetailWindowView: View {
    let photoId: String

    @Environment(\.appDependencies) private var dependencies
    @State private var path = NavigationPath()
    @Namespace private var detachedNamespace

    var body: some View {
        NavigationStack(path: $path) {
            PhotoDetailsView(
                photoId: photoId,
                initialPhoto: dependencies.getPhotoPreview(photoId),
                makeViewModel: dependencies.makePhotoDetailsViewModel,
                heroNamespace: detachedNamespace,
                isDetachedRoot: true,
                onUserSelect: { username in
                    AppNavigationDefaults.push(.user(username: username), onto: $path)
                },
                onTagSelect: { tag in
                    AppNavigationDefaults.push(.search(query: tag), onto: $path)
                })
                .appNavigationDestinations(path: $path, heroNamespace: detachedNamespace)
        }
        .environment(\.isInDetachedWindow, true)
        .onReceive(NotificationCenter.default.publisher(for: DetachedPhotoDetailReset.notificationName)) { notification in
            if let targetId = notification.userInfo?[DetachedPhotoDetailReset.photoIdUserInfoKey] as? String,
               targetId == photoId,
               !path.isEmpty
            {
                path = NavigationPath()
            }
        }
    }
}
