import CoreModel
import SwiftUI

// MARK: - Unified Navigation Routes & Hero Continuity

enum AppNavigationDefaults {
    static let zoomTransitionCornerRadius: CGFloat = 12

    static func photoSourceID(_ photoId: String) -> String {
        "photo-\(photoId)"
    }

    static func userSourceID(_ username: String) -> String {
        "user-\(username)"
    }

    @MainActor
    static func push(_ route: AppRoute, onto path: Binding<NavigationPath>) {
        #if os(macOS)
        withAnimation(.easeInOut(duration: 0.28)) {
            path.wrappedValue.append(route)
        }
        #else
        path.wrappedValue.append(route)
        #endif
    }
}

enum AppRoute: Hashable {
    case photo(id: String)
    case collection(id: String)
    case user(username: String)
    case search(query: String)
}

extension EnvironmentValues {
    @Entry var heroNamespace: Namespace.ID?
}

// MARK: - Injectable Preview Cache Seeding

struct PreviewSeeder: @unchecked Sendable {
    let seedPhoto: @MainActor (Photo) -> Void
    let seedCollection: @MainActor (PhotoCollection) -> Void
    let seedUser: @MainActor (User) -> Void

    static let noop = PreviewSeeder(
        seedPhoto: { _ in },
        seedCollection: { _ in },
        seedUser: { _ in })
}

extension EnvironmentValues {
    @Entry var previewSeeder: PreviewSeeder = .noop
}

// MARK: - Root Search Routing, Focus & Tab Bar Visibility Contracts

#if os(iOS)
extension View {
    /// Hides the system tab bar on iOS 17-25 (where `FloatingTabCapsule` replaces it),
    /// and preserves the native iOS 26+ Liquid Glass tab bar unless `hideOnModernOS` is true.
    @ViewBuilder
    func adaptiveTabBarVisibility(hideOnModernOS: Bool = false) -> some View {
        if #available(iOS 26.0, *) {
            if hideOnModernOS {
                toolbar(.hidden, for: .tabBar)
            } else {
                self
            }
        } else {
            toolbar(.hidden, for: .tabBar)
        }
    }
}
#endif

extension EnvironmentValues {
    @Entry var openRootSearch: (() -> Void)?

    @Entry var searchFocusTrigger: Int = 0

    @Entry var isInDetachedWindow: Bool = false
}
