import CoreModel
import SwiftUI

#if os(macOS)
import AppKit
#elseif os(iOS)
import UIKit
#endif

// MARK: - Container-Width Environment & Quantized Measurement

private struct ContainerWidthKey: EnvironmentKey {
    static let defaultValue: CGFloat = 0
}

extension EnvironmentValues {
    var containerWidth: CGFloat {
        get { self[ContainerWidthKey.self] }
        set { self[ContainerWidthKey.self] = newValue }
    }
}

private struct ContainerWidthPreferenceKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        let next = nextValue()
        if next > 0 {
            value = next
        }
    }
}

private struct ContainerWidthReaderModifier: ViewModifier {
    @Binding var containerWidth: CGFloat

    func body(content: Content) -> some View {
        if #available(iOS 18.0, macOS 15.0, *) {
            content
                .onGeometryChange(for: CGFloat.self) { proxy in
                    AdaptiveLayoutHelper.quantizeWidth(proxy.size.width)
                } action: { _, newWidth in
                    if newWidth > 0, abs(newWidth - containerWidth) >= 4 {
                        containerWidth = newWidth
                    }
                }
                .environment(\.containerWidth, containerWidth)
        } else {
            content
                .background {
                    GeometryReader { proxy in
                        Color.clear.preference(
                            key: ContainerWidthPreferenceKey.self,
                            value: AdaptiveLayoutHelper.quantizeWidth(proxy.size.width))
                    }
                }
                .onPreferenceChange(ContainerWidthPreferenceKey.self) { newWidth in
                    if newWidth > 0, abs(newWidth - containerWidth) >= 4 {
                        containerWidth = newWidth
                    }
                }
                .environment(\.containerWidth, containerWidth)
        }
    }
}

extension View {
    /// Measures and propagates quantized container width to both the owning view's state and `\.containerWidth`.
    func measureContainerWidth(_ containerWidth: Binding<CGFloat>) -> some View {
        modifier(ContainerWidthReaderModifier(containerWidth: containerWidth))
    }
}

// MARK: - AdaptiveLayoutHelper

enum AdaptiveLayoutHelper {
    private static let quantizeStepPt: CGFloat = 8
    private static let minPhotoAspectRatio: CGFloat = 0.4
    private static let maxPhotoAspectRatio: CGFloat = 2.5
    static let masonrySpacingWeight: CGFloat = 0.04

    static func quantizeWidth(_ rawWidth: CGFloat) -> CGFloat {
        guard rawWidth > 0 else { return 0 }
        let bucket = Int(rawWidth / quantizeStepPt) * Int(quantizeStepPt)
        return CGFloat(max(Int(quantizeStepPt), bucket))
    }

    static func displayScale() -> CGFloat {
        #if os(iOS)
        UIScreen.main.scale
        #elseif os(macOS)
        NSScreen.main?.backingScaleFactor ?? 2.0
        #else
        2.0
        #endif
    }

    static func effectiveWidth(containerWidth: CGFloat, fallback: CGFloat = 390) -> CGFloat {
        containerWidth > 0 ? containerWidth : fallback
    }

    #if os(iOS)
    static func getColumnCount(containerWidth: CGFloat, sizeClass: UserInterfaceSizeClass?) -> Int {
        if containerWidth > 0 {
            return photoColumnCount(for: containerWidth)
        }
        return sizeClass == .regular ? 3 : 2
    }

    static func getCollectionColumnCount(containerWidth: CGFloat, sizeClass: UserInterfaceSizeClass?) -> Int {
        if containerWidth > 0 {
            return collectionColumnCount(for: containerWidth)
        }
        return sizeClass == .regular ? 2 : 1
    }
    #else
    static func getColumnCount(containerWidth: CGFloat) -> Int {
        if containerWidth > 0 {
            return photoColumnCount(for: containerWidth)
        }
        return 3
    }

    static func getCollectionColumnCount(containerWidth: CGFloat) -> Int {
        if containerWidth > 0 {
            return collectionColumnCount(for: containerWidth)
        }
        return 2
    }
    #endif

    /// Computes 2–5 photo grid columns from actual measured container width.
    static func photoColumnCount(for containerWidth: CGFloat) -> Int {
        switch containerWidth {
        case 1200...:
            5
        case 840..<1200:
            4
        case 600..<840:
            3
        default:
            2
        }
    }

    /// Computes 1–3 collection columns from actual measured container width.
    static func collectionColumnCount(for containerWidth: CGFloat) -> Int {
        switch containerWidth {
        case 960...:
            3
        case 600..<960:
            2
        default:
            1
        }
    }

    static func calculateItemWidthPx(containerWidth: CGFloat, columnCount: Int) -> Int {
        let resolvedWidth = effectiveWidth(containerWidth: containerWidth)
        let spacing: CGFloat = 8 * CGFloat(columnCount + 1)
        let availableWidth = max(120, resolvedWidth - spacing)
        let widthPt = availableWidth / CGFloat(max(1, columnCount))
        return Int(widthPt * displayScale())
    }

    static func calculateCollectionCardWidthPt(containerWidth: CGFloat, columnCount: Int) -> CGFloat {
        let resolvedWidth = effectiveWidth(containerWidth: containerWidth, fallback: 390)
        let horizontalPadding: CGFloat = 24
        let columnSpacing = CGFloat(max(0, columnCount - 1) * 16)
        return max(200, (resolvedWidth - horizontalPadding - columnSpacing) / CGFloat(max(1, columnCount)))
    }

    struct IndexedItem<T>: Identifiable {
        let index: Int
        let item: T
        let id: String

        var element: T {
            item
        }
    }

    struct MasonryChunk<T>: Identifiable {
        let id: Int
        let items: [IndexedItem<T>]
    }

    /// Returns a clamped width-to-height aspect ratio for deterministic card framing.
    static func clampedPhotoAspectRatio(width: Int, height: Int) -> CGFloat {
        guard width > 0, height > 0 else { return 1.0 }
        let raw = CGFloat(width) / CGFloat(height)
        return min(max(raw, minPhotoAspectRatio), maxPhotoAspectRatio)
    }

    /// Returns normalized card height (`height / width`) plus vertical spacing weight for shortest-column balancing.
    static func normalizedPhotoHeight(for photo: Photo) -> CGFloat {
        let aspectRatio = clampedPhotoAspectRatio(width: Int(photo.width), height: Int(photo.height))
        return (1.0 / aspectRatio) + masonrySpacingWeight
    }

    /// Returns whether reaching `currentIndex` should trigger next-page loading for the given grid width.
    static func shouldTriggerPagination(currentIndex: Int, totalCount: Int, columnCount: Int) -> Bool {
        guard totalCount > 0, currentIndex >= 0 else { return false }
        let threshold = max(4, max(1, columnCount) * 2)
        return currentIndex >= totalCount - threshold
    }

    static func chunkItems<T>(from items: [T], batchSize: Int, idOf: (T) -> String) -> [MasonryChunk<T>] {
        guard !items.isEmpty else { return [] }
        let resolvedBatchSize = max(1, batchSize)
        var chunks: [MasonryChunk<T>] = []
        chunks.reserveCapacity((items.count + resolvedBatchSize - 1) / resolvedBatchSize)

        var startIndex = 0
        var chunkIndex = 0
        while startIndex < items.count {
            let endIndex = min(startIndex + resolvedBatchSize, items.count)
            var chunkItems: [IndexedItem<T>] = []
            chunkItems.reserveCapacity(endIndex - startIndex)
            for idx in startIndex..<endIndex {
                let element = items[idx]
                chunkItems.append(IndexedItem(index: idx, item: element, id: idOf(element)))
            }
            chunks.append(MasonryChunk(id: chunkIndex, items: chunkItems))
            startIndex = endIndex
            chunkIndex += 1
        }
        return chunks
    }

    /// Splits photos into prefix-stable masonry chunks, closing each chunk once it reaches
    /// `minBatchSize` and its shortest-column heights converge within `maxHeightSpread`
    /// (or at `maxBatchSize` to bound per-chunk memory).
    static func chunkPhotosForMasonry(
        from photos: [Photo],
        totalColumns: Int,
        minBatchSize: Int = 24,
        maxBatchSize: Int = 36,
        maxHeightSpread: CGFloat = 0.35) -> [MasonryChunk<Photo>]
    {
        guard !photos.isEmpty else { return [] }
        let columnCount = max(1, totalColumns)
        let resolvedMin = max(1, minBatchSize)
        let resolvedMax = max(resolvedMin, maxBatchSize)
        let resolvedSpread = max(0, maxHeightSpread)

        var chunks: [MasonryChunk<Photo>] = []
        var currentItems: [IndexedItem<Photo>] = []
        currentItems.reserveCapacity(resolvedMax)
        var columnHeights = Array(repeating: CGFloat(0), count: columnCount)
        var chunkIndex = 0

        for (offset, photo) in photos.enumerated() {
            var targetColumn = 0
            var minHeight = columnHeights[0]
            for col in 1..<columnCount where columnHeights[col] < minHeight {
                minHeight = columnHeights[col]
                targetColumn = col
            }

            currentItems.append(IndexedItem(index: offset, item: photo, id: photo.id))
            columnHeights[targetColumn] += normalizedPhotoHeight(for: photo)

            if currentItems.count >= resolvedMin {
                let spread = (columnHeights.max() ?? 0) - (columnHeights.min() ?? 0)
                if spread <= resolvedSpread || currentItems.count >= resolvedMax {
                    chunks.append(MasonryChunk(id: chunkIndex, items: currentItems))
                    currentItems = []
                    currentItems.reserveCapacity(resolvedMax)
                    columnHeights = Array(repeating: CGFloat(0), count: columnCount)
                    chunkIndex += 1
                }
            }
        }

        if !currentItems.isEmpty {
            chunks.append(MasonryChunk(id: chunkIndex, items: currentItems))
        }
        return chunks
    }

    /// Computes deterministic shortest-column card frames and total height for a masonry block.
    static func computeMasonryFrames(
        itemHeights: [CGFloat],
        width: CGFloat,
        columns: Int,
        spacing: CGFloat) -> (frames: [CGRect], totalHeight: CGFloat)
    {
        guard width.isFinite, width > 0, !itemHeights.isEmpty else {
            return ([], 0)
        }
        let columnCount = max(1, columns)
        let totalSpacing = spacing * CGFloat(max(0, columnCount - 1))
        let columnWidth = max(1, (width - totalSpacing) / CGFloat(columnCount))

        var columnHeights = Array(repeating: CGFloat(0), count: columnCount)
        var frames: [CGRect] = []
        frames.reserveCapacity(itemHeights.count)

        for rawHeight in itemHeights {
            var targetColumn = 0
            var minHeight = columnHeights[0]
            for colIndex in 1..<columnCount where columnHeights[colIndex] < minHeight {
                minHeight = columnHeights[colIndex]
                targetColumn = colIndex
            }

            let itemHeight = max(1, rawHeight)
            let originX = CGFloat(targetColumn) * (columnWidth + spacing)
            let originY = columnHeights[targetColumn]

            frames.append(CGRect(x: originX, y: originY, width: columnWidth, height: itemHeight))
            columnHeights[targetColumn] = originY + itemHeight + spacing
        }

        let maxColumnHeight = columnHeights.max() ?? 0
        let totalHeight = max(0, maxColumnHeight - spacing)
        return (frames, totalHeight)
    }

    static func partitionIntoColumns<T>(from items: [T], totalColumns: Int, idOf: (T) -> String) -> [[IndexedItem<T>]] {
        guard totalColumns > 0 else { return [] }
        var buckets = Array(repeating: [IndexedItem<T>](), count: totalColumns)
        for (offset, element) in items.enumerated() {
            buckets[offset % totalColumns].append(IndexedItem(index: offset, item: element, id: idOf(element)))
        }
        return buckets
    }

    /// Distributes photos across columns using deterministic greedy shortest-column placement.
    static func partitionPhotosIntoColumns(from photos: [Photo], totalColumns: Int) -> [[IndexedItem<Photo>]] {
        guard totalColumns > 0 else { return [] }
        var buckets = Array(repeating: [IndexedItem<Photo>](), count: totalColumns)
        var columnHeights = Array(repeating: CGFloat(0), count: totalColumns)

        for (offset, photo) in photos.enumerated() {
            var targetColumn = 0
            var minHeight = columnHeights[0]
            for col in 1..<totalColumns where columnHeights[col] < minHeight {
                minHeight = columnHeights[col]
                targetColumn = col
            }
            buckets[targetColumn].append(IndexedItem(index: offset, item: photo, id: photo.id))
            columnHeights[targetColumn] += normalizedPhotoHeight(for: photo)
        }
        return buckets
    }

    static func partitionCollectionsIntoColumns(from collections: [PhotoCollection], totalColumns: Int) -> [[IndexedItem<PhotoCollection>]] {
        partitionIntoColumns(from: collections, totalColumns: totalColumns, idOf: \.id)
    }
}

enum URLHelper {
    static func open(_ url: URL) {
        #if os(iOS)
        UIApplication.shared.open(url)
        #else
        NSWorkspace.shared.open(url)
        #endif
    }

    static func canOpen(_ url: URL) -> Bool {
        #if os(iOS)
        UIApplication.shared.canOpenURL(url)
        #else
        true
        #endif
    }
}
