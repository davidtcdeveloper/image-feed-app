import CoreModel
import SwiftUI

/// Deterministic shortest-column SwiftUI `Layout` that places every subview in a single pass
/// without relying on sibling `LazyVStack` containers inside an `HStack`.
struct MasonryLayout: Layout {
    let columns: Int
    let spacing: CGFloat

    init(columns: Int, spacing: CGFloat = 8) {
        self.columns = max(1, columns)
        self.spacing = spacing
    }

    struct Cache {
        var width: CGFloat = -1
        var columns: Int = 0
        var spacing: CGFloat = 0
        var frames: [CGRect] = []
        var totalHeight: CGFloat = 0
    }

    func makeCache(subviews _: Subviews) -> Cache {
        Cache()
    }

    func updateCache(_ cache: inout Cache, subviews _: Subviews) {
        cache.width = -1
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Cache) -> CGSize {
        guard let proposedWidth = proposal.width, proposedWidth.isFinite, proposedWidth > 0 else {
            return .zero
        }
        guard !subviews.isEmpty else {
            return CGSize(width: proposedWidth, height: 0)
        }
        let layout = computeLayout(width: proposedWidth, subviews: subviews, cache: &cache)
        return CGSize(width: proposedWidth, height: layout.totalHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal _: ProposedViewSize, subviews: Subviews, cache: inout Cache) {
        guard bounds.width.isFinite, bounds.width > 0, !subviews.isEmpty else { return }
        let layout = computeLayout(width: bounds.width, subviews: subviews, cache: &cache)
        for (index, subview) in subviews.enumerated() where index < layout.frames.count {
            let frame = layout.frames[index]
            subview.place(
                at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY),
                anchor: .topLeading,
                proposal: ProposedViewSize(width: frame.width, height: frame.height))
        }
    }

    private func computeLayout(
        width: CGFloat,
        subviews: Subviews,
        cache: inout Cache) -> (frames: [CGRect], totalHeight: CGFloat)
    {
        if abs(cache.width - width) < 0.01,
           cache.columns == columns,
           cache.spacing == spacing,
           cache.frames.count == subviews.count
        {
            return (cache.frames, cache.totalHeight)
        }

        let columnCount = max(1, columns)
        let totalSpacing = spacing * CGFloat(max(0, columnCount - 1))
        let columnWidth = max(1, (width - totalSpacing) / CGFloat(columnCount))
        let childProposal = ProposedViewSize(width: columnWidth, height: nil)
        let measuredHeights = subviews.map { subview in
            max(1, subview.sizeThatFits(childProposal).height)
        }
        let layout = AdaptiveLayoutHelper.computeMasonryFrames(
            itemHeights: measuredHeights,
            width: width,
            columns: columnCount,
            spacing: spacing)

        cache.width = width
        cache.columns = columns
        cache.spacing = spacing
        cache.frames = layout.frames
        cache.totalHeight = layout.totalHeight
        return layout
    }
}

/// Triggers pagination only when a card meeting the threshold actually enters the scroll viewport
/// (using `onScrollVisibilityChange` on iOS 18+/macOS 15+, falling back to `onAppear` on iOS 17/macOS 14).
/// Preserves stable view identity across `shouldTrigger` changes so child image state is never reset.
struct PaginationTriggerModifier: ViewModifier {
    let shouldTrigger: Bool
    let onTrigger: (() -> Void)?

    func body(content: Content) -> some View {
        if let onTrigger {
            if #available(iOS 18.0, macOS 15.0, *) {
                content
                    .onScrollVisibilityChange(threshold: 0.05) { isVisible in
                        if isVisible, shouldTrigger {
                            onTrigger()
                        }
                    }
            } else {
                content
                    .onAppear {
                        if shouldTrigger {
                            onTrigger()
                        }
                    }
            }
        } else {
            content
        }
    }
}

extension View {
    func onPaginationTrigger(shouldTrigger: Bool, onTrigger: (() -> Void)?) -> some View {
        modifier(PaginationTriggerModifier(shouldTrigger: shouldTrigger, onTrigger: onTrigger))
    }
}

/// Unified page-chunked masonry photo grid container used across Feed, Favorites, Search,
/// Collection Details, and User Profile screens.
///
/// Virtualization occurs strictly at the chunk level inside a single outer `LazyVStack`;
/// each chunk resolves card frames deterministically with `MasonryLayout` (zero sibling `LazyVStack`s).
struct PhotoMasonryGrid<ItemContent: View>: View {
    static var defaultMinBatchSize: Int {
        24
    }

    static var defaultMaxBatchSize: Int {
        36
    }

    @Environment(\.containerWidth) private var envContainerWidth
    #if os(iOS)
    @Environment(\.horizontalSizeClass) private var sizeClass
    #endif
    @State private var fallbackWidth: CGFloat = 0

    let photos: [Photo]
    let spacing: CGFloat
    let fixedBatchSize: Int?
    let excludedUserHeroUsernames: Set<String>
    let onLoadMore: (() -> Void)?
    let cardContent: (AdaptiveLayoutHelper.IndexedItem<Photo>, Int, Bool) -> ItemContent

    init(
        photos: [Photo],
        spacing: CGFloat = 8,
        batchSize: Int? = nil,
        excludedUserHeroUsernames: Set<String> = [],
        onLoadMore: (() -> Void)? = nil,
        @ViewBuilder cardContent: @escaping (AdaptiveLayoutHelper.IndexedItem<Photo>, Int, Bool) -> ItemContent)
    {
        self.photos = photos
        self.spacing = spacing
        self.fixedBatchSize = batchSize.map { max(1, $0) }
        self.excludedUserHeroUsernames = excludedUserHeroUsernames
        self.onLoadMore = onLoadMore
        self.cardContent = cardContent
    }

    private var resolvedWidth: CGFloat {
        envContainerWidth > 0 ? envContainerWidth : fallbackWidth
    }

    private var columnCount: Int {
        if resolvedWidth > 0 {
            return AdaptiveLayoutHelper.photoColumnCount(for: resolvedWidth)
        }
        #if os(iOS)
        return AdaptiveLayoutHelper.getColumnCount(containerWidth: 0, sizeClass: sizeClass)
        #else
        return AdaptiveLayoutHelper.getColumnCount(containerWidth: 0)
        #endif
    }

    private var chunks: [AdaptiveLayoutHelper.MasonryChunk<Photo>] {
        if let fixedBatchSize {
            return AdaptiveLayoutHelper.chunkItems(from: photos, batchSize: fixedBatchSize, idOf: \.id)
        }
        return AdaptiveLayoutHelper.chunkPhotosForMasonry(
            from: photos,
            totalColumns: columnCount,
            minBatchSize: Self.defaultMinBatchSize,
            maxBatchSize: Self.defaultMaxBatchSize)
    }

    var body: some View {
        Group {
            if resolvedWidth > 0 {
                let firstUserPhotoIDs = Self.firstPhotoIDsByUsername(
                    from: photos,
                    excluding: excludedUserHeroUsernames)

                LazyVStack(spacing: spacing) {
                    ForEach(chunks) { chunk in
                        MasonryLayout(columns: columnCount, spacing: spacing) {
                            ForEach(chunk.items) { indexed in
                                let isUserHeroSource = firstUserPhotoIDs.contains(indexed.item.id)
                                let shouldPaginate = AdaptiveLayoutHelper.shouldTriggerPagination(
                                    currentIndex: indexed.index,
                                    totalCount: photos.count,
                                    columnCount: columnCount)
                                cardContent(indexed, columnCount, isUserHeroSource)
                                    .onPaginationTrigger(shouldTrigger: shouldPaginate, onTrigger: onLoadMore)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .top)
                    }
                }
            } else {
                Color.clear
                    .frame(maxWidth: .infinity, minHeight: 1)
            }
        }
        .background {
            if envContainerWidth <= 0 {
                Color.clear
                    .measureContainerWidth($fallbackWidth)
            }
        }
        .environment(\.containerWidth, resolvedWidth)
    }

    static func firstPhotoIDsByUsername(from photos: [Photo], excluding excludedUsernames: Set<String> = []) -> Set<String> {
        var seenUsernames = excludedUsernames
        var firstPhotoIDs = Set<String>()
        firstPhotoIDs.reserveCapacity(photos.count)
        for photo in photos where seenUsernames.insert(photo.user.username).inserted {
            firstPhotoIDs.insert(photo.id)
        }
        return firstPhotoIDs
    }
}
