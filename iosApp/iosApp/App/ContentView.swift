import CoreModel
import SwiftUI

struct ContentView: View {
    @State private var selectedTab: AppRootTab = .photos
    @State private var photosPath = NavigationPath()
    @State private var collectionsPath = NavigationPath()
    @State private var favoritesPath = NavigationPath()
    @State private var searchPath = NavigationPath()
    @State private var searchFocusTrigger = 0
    @State private var isPhotosDetailPresented = false
    @State private var isFavoritesDetailPresented = false
    @State private var dismissPhotosHeroTrigger = 0
    private let initialFeedViewModel: FeedViewModel?
    private let initialSearchViewModel: SearchViewModel?

    init() {
        self.initialFeedViewModel = nil
        self.initialSearchViewModel = nil
    }

    #if DEBUG
    init(
        initialFeedViewModel: FeedViewModel?,
        initialSearchViewModel: SearchViewModel? = nil,
        initialTab: AppRootTab = .photos)
    {
        self.initialFeedViewModel = initialFeedViewModel
        self.initialSearchViewModel = initialSearchViewModel
        self._selectedTab = State(initialValue: initialTab)
    }
    #endif

    private var isCapsuleVisible: Bool {
        switch selectedTab {
        case .photos:
            photosPath.isEmpty && !isPhotosDetailPresented
        case .collections:
            collectionsPath.isEmpty
        case .favorites:
            favoritesPath.isEmpty && !isFavoritesDetailPresented
        case .search:
            searchPath.isEmpty
        }
    }

    var body: some View {
        #if os(iOS)
        PlatformNavigationShell(
            selectedTab: $selectedTab,
            isCapsuleVisible: isCapsuleVisible)
        {
            LegacyCoordinatorReader { coordinator in
                PhotosFeedTabView(
                    path: $photosPath,
                    isDetailPresented: $isPhotosDetailPresented,
                    coordinator: coordinator,
                    initialViewModel: initialFeedViewModel,
                    dismissHeroOverlayTrigger: dismissPhotosHeroTrigger)
            }
        } collectionsContent: {
            CollectionsFeedTabView(path: $collectionsPath)
        } favoritesContent: {
            LegacyCoordinatorReader { coordinator in
                FavoritesTabView(
                    path: $favoritesPath,
                    isDetailPresented: $isFavoritesDetailPresented,
                    coordinator: coordinator)
            }
        } searchContent: {
            SearchTabView(path: $searchPath, initialViewModel: initialSearchViewModel)
        }
        .environment(\.openRootSearch, openRootSearch)
        .environment(\.searchFocusTrigger, searchFocusTrigger)
        .onOpenURL(perform: handleOpenURL)
        .background {
            Button("") {
                openRootSearch()
            }
            .keyboardShortcut("f", modifiers: .command)
            .frame(width: 0, height: 0)
            .opacity(0)
            .accessibilityHidden(true)
        }
        #else
        MacOSContentView(initialFeedViewModel: initialFeedViewModel)
        #endif
    }

    private func openRootSearch() {
        selectedTab = .search
        searchPath = NavigationPath()
        searchFocusTrigger += 1
    }

    #if os(iOS)
    private func handleOpenURL(_ url: URL) {
        guard let photoId = DeepLinkParser.parsePhotoId(url) else { return }
        selectedTab = .photos
        dismissPhotosHeroTrigger += 1
        AppNavigationDefaults.push(.photo(id: photoId), onto: $photosPath)
    }
    #endif
}

#if os(iOS)
private struct LegacyCoordinatorReader<Content: View>: View {
    @Environment(\.legacyCapsuleCoordinator) private var coordinator
    @ViewBuilder let content: (CapsuleScrollCoordinator?) -> Content

    var body: some View {
        content(coordinator)
    }
}
#endif
