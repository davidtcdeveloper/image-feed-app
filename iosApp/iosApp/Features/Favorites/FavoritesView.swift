import CoreModel
import FeatureFavorites
import SwiftUI

struct FavoritesView: View {
    @State private var containerWidth: CGFloat = 0
    @State private var viewModel: FavoritesViewModel?

    private let makeViewModel: (() -> FeatureFavorites.FavoritesViewModel)?
    private let heroNamespace: Namespace.ID?
    private let selectedHeroPhotoId: String?
    private let isHeroOverlayActive: Bool
    private let onPhotoSelect: (Photo) -> Void
    private let onUserSelect: (String) -> Void
    private let onScrollOffsetChange: ((CGFloat) -> Void)?
    private let onScrollReset: (() -> Void)?

    @ScaledMetric(relativeTo: .largeTitle) private var emptyIconSize: CGFloat = 40

    init(
        initialViewModel: FavoritesViewModel? = nil,
        makeViewModel: (() -> FeatureFavorites.FavoritesViewModel)? = nil,
        heroNamespace: Namespace.ID? = nil,
        selectedHeroPhotoId: String? = nil,
        isHeroOverlayActive: Bool = false,
        onPhotoSelect: @escaping (Photo) -> Void,
        onUserSelect: @escaping (String) -> Void,
        onScrollOffsetChange: ((CGFloat) -> Void)? = nil,
        onScrollReset: (() -> Void)? = nil)
    {
        self._viewModel = State(initialValue: initialViewModel)
        self.makeViewModel = makeViewModel
        self.heroNamespace = heroNamespace
        self.selectedHeroPhotoId = selectedHeroPhotoId
        self.isHeroOverlayActive = isHeroOverlayActive
        self.onPhotoSelect = onPhotoSelect
        self.onUserSelect = onUserSelect
        self.onScrollOffsetChange = onScrollOffsetChange
        self.onScrollReset = onScrollReset
    }

    var body: some View {
        ZStack {
            GlassTheme.canvasBackgroundColor
                .ignoresSafeArea()

            if let viewModel {
                if viewModel.isLoading, viewModel.photos.isEmpty {
                    ProgressView()
                        .tint(.primary)
                } else if viewModel.photos.isEmpty {
                    VStack(spacing: 14) {
                        Image(systemName: "bookmark")
                            .font(.system(size: emptyIconSize, weight: .medium))
                            .glassVibrancy(.secondary)
                        Text("No saved photos yet")
                            .font(.headline)
                            .glassVibrancy(.primary)
                        Text("Tap the bookmark button on any photo to save it locally on this device.")
                            .font(.subheadline)
                            .glassVibrancy(.secondary)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 32)
                    }
                    .padding(24)
                } else {
                    ScrollView {
                        VStack(spacing: 8) {
                            #if os(iOS)
                            if #unavailable(iOS 18.0) {
                                GeometryReader { proxy in
                                    let rawY = proxy.frame(in: .named("favoritesFeedScroll")).minY
                                    let quantizedY = CGFloat(Int(rawY / 8) * 8)
                                    Color.clear.preference(
                                        key: FeedScrollOffsetKey.self,
                                        value: quantizedY)
                                }
                                .frame(height: 0)
                            }
                            #endif

                            PhotoMasonryGrid(photos: viewModel.photos) { indexed, columnCount, isUserHeroSource in
                                let photo = indexed.item
                                PhotoGridCard(
                                    photo: photo,
                                    columnCount: columnCount,
                                    heroNamespace: heroNamespace,
                                    isHeroSource: selectedHeroPhotoId != photo.id,
                                    isUserHeroSource: isUserHeroSource,
                                    onSelect: {
                                        onPhotoSelect(photo)
                                    },
                                    onUserSelect: { username in
                                        onUserSelect(username)
                                    },
                                    contextMenu: {
                                        Button(role: .destructive) {
                                            viewModel.removeFavorite(photoId: photo.id)
                                        } label: {
                                            Label("Remove Bookmark", systemImage: "bookmark.slash")
                                        }
                                    })
                            }
                            .padding(.horizontal, 8)
                            .padding(.top, 8)
                        }
                        .padding(.bottom, 80)
                    }
                    .satinScrollEdge()
                    #if os(iOS)
                    .modifier(FeedScrollTrackingModifier(coordinateSpaceName: "favoritesFeedScroll") { offset in
                        onScrollOffsetChange?(offset)
                    })
                    #endif
                }

                if !isHeroOverlayActive, let banner = viewModel.toastBanner {
                    VStack {
                        GlassToastPill(banner: banner)
                            .padding(.top, 12)
                        Spacer()
                    }
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .zIndex(0.5)
                }
            } else {
                ProgressView()
                    .tint(.primary)
            }
        }
        .navigationTitle("FAVORITES")
        .measureContainerWidth($containerWidth)
        .task {
            if viewModel == nil, let makeViewModel {
                viewModel = FavoritesViewModel(makeViewModel: makeViewModel)
            }
        }
        #if os(iOS)
        .satinNavigationBar()
        .toolbar(isHeroOverlayActive ? .hidden : .visible, for: .navigationBar)
        .adaptiveTabBarVisibility(hideOnModernOS: isHeroOverlayActive)
        #endif
        .onDisappear {
            onScrollReset?()
        }
    }
}
