import CoreModel
import FeatureFeed
import SwiftUI

struct PhotosFeedView: View {
    @State private var containerWidth: CGFloat = 0
    @State private var viewModel: FeedViewModel?

    private let makeFeedViewModel: (() -> FeatureFeed.FeedViewModel)?
    private let makeRandomPhotoViewModel: (() -> RandomPhotoViewModel)?
    private let onSeedPhotoPreview: ((Photo) -> Void)?
    private let heroNamespace: Namespace.ID?
    private let selectedHeroPhotoId: String?
    private let isHeroOverlayActive: Bool
    private let onPhotoSelect: (Photo) -> Void
    private let onUserSelect: (String) -> Void
    private let onRandomPhotoWillPresent: (() -> Void)?
    private let onRandomPhotoSelect: (String) -> Void
    private let onScrollOffsetChange: ((CGFloat) -> Void)?
    private let onScrollReset: (() -> Void)?

    @State private var isShaking = false
    @State private var shakeFeedbackTrigger = 0
    @Namespace private var categoryNamespace

    init(
        initialViewModel: FeedViewModel? = nil,
        makeFeedViewModel: (() -> FeatureFeed.FeedViewModel)? = nil,
        makeRandomPhotoViewModel: (() -> RandomPhotoViewModel)? = nil,
        onSeedPhotoPreview: ((Photo) -> Void)? = nil,
        heroNamespace: Namespace.ID? = nil,
        selectedHeroPhotoId: String? = nil,
        isHeroOverlayActive: Bool = false,
        onPhotoSelect: @escaping (Photo) -> Void,
        onUserSelect: @escaping (String) -> Void,
        onRandomPhotoWillPresent: (() -> Void)? = nil,
        onRandomPhotoSelect: @escaping (String) -> Void,
        onScrollOffsetChange: ((CGFloat) -> Void)? = nil,
        onScrollReset: (() -> Void)? = nil)
    {
        self._viewModel = State(initialValue: initialViewModel)
        self.makeFeedViewModel = makeFeedViewModel
        self.makeRandomPhotoViewModel = makeRandomPhotoViewModel
        self.onSeedPhotoPreview = onSeedPhotoPreview
        self.heroNamespace = heroNamespace
        self.selectedHeroPhotoId = selectedHeroPhotoId
        self.isHeroOverlayActive = isHeroOverlayActive
        self.onPhotoSelect = onPhotoSelect
        self.onUserSelect = onUserSelect
        self.onRandomPhotoWillPresent = onRandomPhotoWillPresent
        self.onRandomPhotoSelect = onRandomPhotoSelect
        self.onScrollOffsetChange = onScrollOffsetChange
        self.onScrollReset = onScrollReset
    }

    var body: some View {
        ZStack {
            GlassTheme.canvasBackgroundColor
                .ignoresSafeArea()

            if let viewModel {
                if viewModel.photos.isEmpty, viewModel.isLoading {
                    VStack(spacing: 0) {
                        categoryBar(viewModel: viewModel)
                        Spacer()
                        ProgressView()
                            .tint(.primary)
                        Spacer()
                    }
                } else if viewModel.photos.isEmpty, viewModel.error != nil {
                    VStack(spacing: 0) {
                        categoryBar(viewModel: viewModel)
                        Spacer()
                        ErrorView(error: viewModel.error ?? String(localized: "Unknown error"), onRetry: {
                            viewModel.refresh()
                        })
                        Spacer()
                    }
                } else {
                    ScrollView {
                        VStack(spacing: 8) {
                            #if os(iOS)
                            if #unavailable(iOS 18.0) {
                                GeometryReader { proxy in
                                    let rawY = proxy.frame(in: .named("photoFeedScroll")).minY
                                    let quantizedY = CGFloat(Int(rawY / 8) * 8)
                                    Color.clear.preference(
                                        key: FeedScrollOffsetKey.self,
                                        value: quantizedY)
                                }
                                .frame(height: 0)
                            }
                            #endif

                            PhotoMasonryGrid(
                                photos: viewModel.photos,
                                onLoadMore: {
                                    viewModel.loadNextPage()
                                },
                                cardContent: { indexed, columnCount, isUserHeroSource in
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
                                        })
                                })
                                .padding(.horizontal, 8)
                                .padding(.top, 4)

                            // Bottom Loading Indicator
                            if viewModel.isLoading {
                                ProgressView()
                                    .tint(.primary)
                                    .padding(.vertical, 16)
                            }
                        }
                        .padding(.bottom, 80)
                    }
                    .accessibilityIdentifier("photos_feed_scroll_view")
                    .satinScrollEdge()
                    #if os(iOS)
                    .modifier(FeedScrollTrackingModifier { offset in
                        onScrollOffsetChange?(offset)
                    })
                    #endif
                    .refreshable {
                        viewModel.refresh()
                    }
                    .safeAreaInset(edge: .top, spacing: 0) {
                        categoryBar(viewModel: viewModel)
                    }
                }
            } else {
                ProgressView()
                    .tint(.primary)
            }

            if isShaking {
                Color.black.opacity(0.45)
                    .ignoresSafeArea()
                    .overlay {
                        VStack(spacing: 16) {
                            ProgressView()
                                .tint(.primary)
                                .controlSize(.large)
                            Text("🎲 Shaking up a random photo…")
                                .font(.headline)
                                .glassVibrancy(.primary)
                        }
                        .environment(\.colorScheme, .dark)
                    }
            }
        }
        .measureContainerWidth($containerWidth)
        .navigationTitle("FEED")
        #if os(iOS)
        .satinNavigationBar()
        .toolbar(isHeroOverlayActive ? .hidden : .visible, for: .navigationBar)
        .adaptiveTabBarVisibility(hideOnModernOS: isHeroOverlayActive)
        #endif
        .toolbar {
            #if os(iOS)
            ToolbarItem(placement: .navigationBarTrailing) {
                PlatformToolbarButton(systemName: "shuffle", accessibilityLabel: "Shuffle") {
                    handleShake()
                }
                .symbolEffect(.bounce, value: shakeFeedbackTrigger)
                .keyboardShortcut("s", modifiers: .command)
            }
            #else
            ToolbarItem(placement: .primaryAction) {
                PlatformToolbarButton(systemName: "shuffle", accessibilityLabel: "Shuffle") {
                    handleShake()
                }
                .symbolEffect(.bounce, value: shakeFeedbackTrigger)
                .keyboardShortcut("s", modifiers: .command)
            }
            #endif
        }
        .task {
            if viewModel == nil, let makeFeedViewModel, let makeRandomPhotoViewModel {
                viewModel = FeedViewModel(
                    makeFeedViewModel: makeFeedViewModel,
                    makeRandomPhotoViewModel: makeRandomPhotoViewModel,
                    onSeedPhotoPreview: onSeedPhotoPreview ?? { _ in })
            }
        }
        .sensoryFeedback(.selection, trigger: viewModel?.selectedTopicSlug ?? "")
        .sensoryFeedback(.impact(weight: .medium), trigger: shakeFeedbackTrigger)
        .onShake {
            handleShake()
        }
        .onDisappear {
            onScrollReset?()
        }
    }

    private func categoryBar(viewModel: FeedViewModel) -> some View {
        FeedCategoryBar(
            topics: viewModel.topics,
            selectedTopicSlug: viewModel.selectedTopicSlug,
            isLoadingTopics: viewModel.isLoadingTopics,
            namespace: categoryNamespace,
            isScrollEnabled: !isHeroOverlayActive && !isShaking)
        { slug in
            viewModel.selectTopic(slug: slug)
        }
        .opacity(isHeroOverlayActive ? 0 : 1)
        .animation(.easeInOut(duration: 0.2), value: isHeroOverlayActive)
    }

    private func handleShake() {
        guard !isShaking, let viewModel else { return }
        shakeFeedbackTrigger += 1
        isShaking = true
        onRandomPhotoWillPresent?()
        viewModel.fetchRandomPhotoId { photoId in
            isShaking = false
            if let photoId {
                onRandomPhotoSelect(photoId)
            }
        }
    }
}

struct FeedCategoryBar: View {
    let topics: [Topic]
    let selectedTopicSlug: String
    let isLoadingTopics: Bool
    let namespace: Namespace.ID
    var isScrollEnabled: Bool = true
    let onSelect: (String) -> Void

    @State private var scrollCoordinator = MacOSHorizontalScrollCoordinator()

    private var orderedSlugs: [String] {
        ["editorial"] + topics.map(\.slug)
    }

    var body: some View {
        ScrollViewReader { proxy in
            HStack(spacing: 0) {
                #if os(macOS)
                if !topics.isEmpty {
                    categoryStepButton(systemName: "chevron.backward", accessibilityLabel: "Previous categories") {
                        stepCategory(by: -3, proxy: proxy)
                    }
                    .padding(.leading, 8)
                }
                #endif

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        CategoryTabButton(title: "Editorial", isSelected: selectedTopicSlug == "editorial", namespace: namespace) {
                            onSelect("editorial")
                        }
                        .id("editorial")

                        if topics.isEmpty, isLoadingTopics {
                            ForEach(0..<6, id: \.self) { _ in
                                Capsule()
                                    .fill(GlassTheme.subtleFillColor)
                                    .frame(width: 80, height: 32)
                                    .opacity(0.6)
                            }
                        } else {
                            ForEach(topics, id: \.slug) { topic in
                                CategoryTabButton(title: topic.title, isSelected: selectedTopicSlug == topic.slug, namespace: namespace) {
                                    onSelect(topic.slug)
                                }
                                .id(topic.slug)
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 5)
                    .animation(.spring(response: 0.35, dampingFraction: 0.8), value: selectedTopicSlug)
                    .macOSHorizontalScroll(isEnabled: isScrollEnabled, coordinator: scrollCoordinator)
                }
                .mask {
                    LinearGradient(
                        stops: [
                            .init(color: .clear, location: 0),
                            .init(color: .black, location: 0.04),
                            .init(color: .black, location: 0.96),
                            .init(color: .clear, location: 1.0),
                        ],
                        startPoint: .leading,
                        endPoint: .trailing)
                }

                #if os(macOS)
                if !topics.isEmpty {
                    categoryStepButton(systemName: "chevron.forward", accessibilityLabel: "Next categories") {
                        stepCategory(by: 3, proxy: proxy)
                    }
                    .padding(.trailing, 8)
                }
                #endif
            }
            .frame(height: 44)
            .floatGlass(shape: Capsule())
            .padding(.horizontal, 12)
            .padding(.top, 4)
            .padding(.bottom, 6)
            .onChange(of: selectedTopicSlug) { _, newSlug in
                let slugs = orderedSlugs
                let maxIndex = max(0, slugs.count - 1)
                if let idx = slugs.firstIndex(of: newSlug) {
                    scrollCoordinator.stepIndex = idx
                    scrollCoordinator.scrollFraction = maxIndex > 0 ? CGFloat(idx) / CGFloat(maxIndex) : 0
                }
                let anchor: UnitPoint = if newSlug == "editorial" {
                    .leading
                } else if newSlug == slugs.last {
                    .trailing
                } else {
                    .center
                }
                withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
                    proxy.scrollTo(newSlug, anchor: anchor)
                }
            }
        }
    }

    #if os(macOS)
    private func categoryStepButton(systemName: String, accessibilityLabel: LocalizedStringKey, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 12, weight: .bold))
                .glassVibrancy(.secondary)
                .frame(width: 28, height: 28)
                .background(Circle().fill(GlassTheme.subtleFillColor))
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(accessibilityLabel))
    }

    private func stepCategory(by delta: Int, proxy: ScrollViewProxy) {
        let slugs = orderedSlugs
        let maxIndex = max(0, slugs.count - 1)
        guard maxIndex > 0 else { return }

        let currentIndex = scrollCoordinator.stepIndex
            ?? Int(round(scrollCoordinator.currentFraction() * CGFloat(maxIndex)))
        let targetIndex = min(max(0, currentIndex + delta), maxIndex)
        scrollCoordinator.stepIndex = targetIndex
        scrollCoordinator.scrollFraction = CGFloat(targetIndex) / CGFloat(maxIndex)

        let targetSlug = slugs[targetIndex]
        let anchor: UnitPoint = if targetIndex == 0 {
            .leading
        } else if targetIndex == maxIndex {
            .trailing
        } else {
            .center
        }
        withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
            proxy.scrollTo(targetSlug, anchor: anchor)
        }
    }
    #endif
}

#if os(iOS)
/// Shake gesture detection support
extension Notification.Name {
    static let deviceDidShake = Notification.Name("MyDeviceDidShakeNotification")
}

extension UIWindow {
    override open func motionEnded(_ motion: UIEvent.EventSubtype, with event: UIEvent?) {
        if motion == .motionShake {
            NotificationCenter.default.post(name: .deviceDidShake, object: nil)
        }
    }
}

struct DeviceShakeViewModifier: ViewModifier {
    let action: () -> Void

    func body(content: Content) -> some View {
        content
            .onAppear()
            .onReceive(NotificationCenter.default.publisher(for: .deviceDidShake)) { _ in
                action()
            }
    }
}

extension View {
    func onShake(perform action: @escaping () -> Void) -> some View {
        modifier(DeviceShakeViewModifier(action: action))
    }
}
#else
extension View {
    func onShake(perform action: @escaping () -> Void) -> some View {
        self // No-op on macOS
    }
}
#endif
