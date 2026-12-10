import CoreModel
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

    private var externalDetailPresented: Binding<Bool>?
    @State private var internalDetailPresented = false
    private var activeDetailPresented: Binding<Bool> {
        externalDetailPresented ?? $internalDetailPresented
    }

    private var coordinator: CapsuleScrollCoordinator?
    private let initialViewModel: FeedViewModel?
    private let dismissHeroOverlayTrigger: Int

    @Namespace private var heroNamespace
    @State private var selectedPhotoForHero: Photo?

    init(
        path: Binding<NavigationPath>? = nil,
        isDetailPresented: Binding<Bool>? = nil,
        coordinator: CapsuleScrollCoordinator? = nil,
        initialViewModel: FeedViewModel? = nil,
        dismissHeroOverlayTrigger: Int = 0)
    {
        self.externalPath = path
        self.externalDetailPresented = isDetailPresented
        self.coordinator = coordinator
        self.initialViewModel = initialViewModel
        self.dismissHeroOverlayTrigger = dismissHeroOverlayTrigger
    }

    private var isLegacyHeroOverlayActive: Bool {
        #if os(iOS)
        if #available(iOS 18.0, *) {
            false
        } else {
            selectedPhotoForHero != nil
        }
        #else
        false
        #endif
    }

    var body: some View {
        NavigationStack(path: activePath) {
            ZStack {
                PhotosFeedView(
                    initialViewModel: initialViewModel,
                    makeFeedViewModel: dependencies.makeFeedViewModel,
                    makeRandomPhotoViewModel: dependencies.makeRandomPhotoViewModel,
                    onSeedPhotoPreview: dependencies.previewSeeder.seedPhoto,
                    heroNamespace: heroNamespace,
                    selectedHeroPhotoId: selectedPhotoForHero?.id,
                    isHeroOverlayActive: isLegacyHeroOverlayActive,
                    onPhotoSelect: { photo in
                        #if os(iOS)
                        if #available(iOS 18.0, *) {
                            AppNavigationDefaults.push(.photo(id: photo.id), onto: activePath)
                        } else {
                            withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                                selectedPhotoForHero = photo
                            }
                        }
                        #else
                        AppNavigationDefaults.push(.photo(id: photo.id), onto: activePath)
                        #endif
                    },
                    onUserSelect: { username in
                        AppNavigationDefaults.push(.user(username: username), onto: activePath)
                    },
                    onRandomPhotoWillPresent: {
                        #if os(iOS)
                        if #unavailable(iOS 18.0), selectedPhotoForHero != nil {
                            withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                                selectedPhotoForHero = nil
                            }
                        }
                        #endif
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

                LegacyHeroPhotoDetailsOverlay(
                    selectedPhoto: $selectedPhotoForHero,
                    heroNamespace: heroNamespace,
                    activePath: activePath)
            }
            .modifier(LegacyHeroOverlaySyncModifier(
                selectedPhoto: $selectedPhotoForHero,
                activeDetailPresented: activeDetailPresented,
                pathCount: activePath.wrappedValue.count))
            .onChange(of: dismissHeroOverlayTrigger) { _, _ in
                #if os(iOS)
                if #unavailable(iOS 18.0), selectedPhotoForHero != nil {
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                        selectedPhotoForHero = nil
                    }
                }
                #endif
            }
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

    private var externalDetailPresented: Binding<Bool>?
    @State private var internalDetailPresented = false
    private var activeDetailPresented: Binding<Bool> {
        externalDetailPresented ?? $internalDetailPresented
    }

    private var coordinator: CapsuleScrollCoordinator?
    private let initialViewModel: FavoritesViewModel?

    @Namespace private var heroNamespace
    @State private var selectedPhotoForHero: Photo?

    init(
        path: Binding<NavigationPath>? = nil,
        isDetailPresented: Binding<Bool>? = nil,
        coordinator: CapsuleScrollCoordinator? = nil,
        initialViewModel: FavoritesViewModel? = nil)
    {
        self.externalPath = path
        self.externalDetailPresented = isDetailPresented
        self.coordinator = coordinator
        self.initialViewModel = initialViewModel
    }

    private var isLegacyHeroOverlayActive: Bool {
        #if os(iOS)
        if #available(iOS 18.0, *) {
            false
        } else {
            selectedPhotoForHero != nil
        }
        #else
        false
        #endif
    }

    var body: some View {
        NavigationStack(path: activePath) {
            ZStack {
                FavoritesView(
                    initialViewModel: initialViewModel,
                    makeViewModel: dependencies.makeFavoritesViewModel,
                    heroNamespace: heroNamespace,
                    selectedHeroPhotoId: selectedPhotoForHero?.id,
                    isHeroOverlayActive: isLegacyHeroOverlayActive,
                    onPhotoSelect: { photo in
                        #if os(iOS)
                        if #available(iOS 18.0, *) {
                            AppNavigationDefaults.push(.photo(id: photo.id), onto: activePath)
                        } else {
                            withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                                selectedPhotoForHero = photo
                            }
                        }
                        #else
                        AppNavigationDefaults.push(.photo(id: photo.id), onto: activePath)
                        #endif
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

                LegacyHeroPhotoDetailsOverlay(
                    selectedPhoto: $selectedPhotoForHero,
                    heroNamespace: heroNamespace,
                    activePath: activePath)
            }
            .modifier(LegacyHeroOverlaySyncModifier(
                selectedPhoto: $selectedPhotoForHero,
                activeDetailPresented: activeDetailPresented,
                pathCount: activePath.wrappedValue.count))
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
