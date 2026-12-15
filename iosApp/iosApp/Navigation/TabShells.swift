import FeatureFeed
import Shared
import SwiftUI

struct PhotosFeedTabView: View {
    @Environment(\.appDependencies) private var dependencies
    private var externalPath: Binding<NavigationPath>?
    @State private var internalPath = NavigationPath()
    private var activePath: Binding<NavigationPath> {
        externalPath ?? $internalPath
    }

    private var coordinator: CapsuleScrollCoordinator?
    private let initialViewModel: FeedViewModel?

    @Namespace private var heroNamespace

    init(
        path: Binding<NavigationPath>? = nil,
        isDetailPresented _: Binding<Bool>? = nil,
        coordinator: CapsuleScrollCoordinator? = nil,
        initialViewModel: FeedViewModel? = nil,
        dismissHeroOverlayTrigger _: Int = 0)
    {
        self.externalPath = path
        self.coordinator = coordinator
        self.initialViewModel = initialViewModel
    }

    var body: some View {
        NavigationStack(path: activePath) {
            PhotosFeedView(
                initialViewModel: initialViewModel,
                makeFeedViewModel: dependencies.makeFeedViewModel,
                makeRandomPhotoViewModel: dependencies.makeRandomPhotoViewModel,
                onSeedPhotoPreview: dependencies.previewSeeder.seedPhoto,
                heroNamespace: heroNamespace,
                onPhotoSelect: { photo in
                    AppNavigationDefaults.push(.photo(id: photo.id), onto: activePath)
                },
                onUserSelect: { username in
                    AppNavigationDefaults.push(.user(username: username), onto: activePath)
                },
                onRandomPhotoSelect: { photoId in
                    AppNavigationDefaults.push(.photo(id: photoId), onto: activePath)
                },
                onScrollOffsetChange: { offset in
                    #if os(iOS)
                    coordinator?.handleScroll(offset: offset)
                    #endif
                },
                onScrollReset: {
                    #if os(iOS)
                    coordinator?.expand()
                    #endif
                })
                .appNavigationDestinations(path: activePath, heroNamespace: heroNamespace)
        }
    }
}

struct CollectionsFeedTabView: View {
    @Environment(\.appDependencies) private var dependencies
    @Environment(\.openRootSearch) private var openRootSearch
    private var externalPath: Binding<NavigationPath>?
    @State private var internalPath = NavigationPath()
    private var activePath: Binding<NavigationPath> {
        externalPath ?? $internalPath
    }

    @Namespace private var heroNamespace

    init(path: Binding<NavigationPath>? = nil) {
        self.externalPath = path
    }

    var body: some View {
        NavigationStack(path: activePath) {
            CollectionsFeedView(
                makeViewModel: dependencies.makeCollectionsFeedViewModel,
                onCollectionSelect: { collectionId in
                    AppNavigationDefaults.push(.collection(id: collectionId), onto: activePath)
                },
                onSearchClick: {
                    if let openRootSearch {
                        openRootSearch()
                    } else {
                        AppNavigationDefaults.push(.search(query: ""), onto: activePath)
                    }
                })
                .appNavigationDestinations(path: activePath, heroNamespace: heroNamespace)
        }
    }
}

struct FavoritesTabView: View {
    @Environment(\.appDependencies) private var dependencies
    private var externalPath: Binding<NavigationPath>?
    @State private var internalPath = NavigationPath()
    private var activePath: Binding<NavigationPath> {
        externalPath ?? $internalPath
    }

    private var coordinator: CapsuleScrollCoordinator?
    private let initialViewModel: FavoritesViewModel?

    @Namespace private var heroNamespace

    init(
        path: Binding<NavigationPath>? = nil,
        isDetailPresented _: Binding<Bool>? = nil,
        coordinator: CapsuleScrollCoordinator? = nil,
        initialViewModel: FavoritesViewModel? = nil)
    {
        self.externalPath = path
        self.coordinator = coordinator
        self.initialViewModel = initialViewModel
    }

    var body: some View {
        NavigationStack(path: activePath) {
            FavoritesView(
                initialViewModel: initialViewModel,
                makeViewModel: dependencies.makeFavoritesViewModel,
                heroNamespace: heroNamespace,
                onPhotoSelect: { photo in
                    AppNavigationDefaults.push(.photo(id: photo.id), onto: activePath)
                },
                onUserSelect: { username in
                    AppNavigationDefaults.push(.user(username: username), onto: activePath)
                },
                onScrollOffsetChange: { offset in
                    #if os(iOS)
                    coordinator?.handleScroll(offset: offset)
                    #endif
                },
                onScrollReset: {
                    #if os(iOS)
                    coordinator?.expand()
                    #endif
                })
                .appNavigationDestinations(path: activePath, heroNamespace: heroNamespace)
        }
    }
}

struct SearchTabView: View {
    @Environment(\.appDependencies) private var dependencies
    private var externalPath: Binding<NavigationPath>?
    @State private var internalPath = NavigationPath()
    private var activePath: Binding<NavigationPath> {
        externalPath ?? $internalPath
    }

    private let initialQuery: String
    private let initialViewModel: SearchViewModel?
    @Namespace private var heroNamespace

    init(
        path: Binding<NavigationPath>? = nil,
        initialQuery: String = "",
        initialViewModel: SearchViewModel? = nil)
    {
        self.externalPath = path
        self.initialQuery = initialQuery
        self.initialViewModel = initialViewModel
    }

    var body: some View {
        NavigationStack(path: activePath) {
            SearchView(
                initialQuery: initialQuery,
                initialViewModel: initialViewModel,
                makeViewModel: dependencies.makeSearchViewModel,
                onPhotoSelect: { photoId in
                    AppNavigationDefaults.push(.photo(id: photoId), onto: activePath)
                },
                onUserSelect: { username in
                    AppNavigationDefaults.push(.user(username: username), onto: activePath)
                },
                onCollectionSelect: { colId in
                    AppNavigationDefaults.push(.collection(id: colId), onto: activePath)
                })
                .appNavigationDestinations(path: activePath, heroNamespace: heroNamespace)
        }
    }
}
