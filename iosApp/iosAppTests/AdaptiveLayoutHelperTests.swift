import CoreModel
import SwiftUI
import XCTest
#if os(iOS)
@testable import iosApp
import UIKit
#elseif os(macOS)
import AppKit
@testable import macosApp
#endif

final class AdaptiveLayoutHelperTests: XCTestCase {
    func testPhotoColumnCountAdaptsToContainerWidth() {
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 375), 2)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 599), 2)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 600), 3)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 839), 3)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 840), 4)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 1199), 4)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 1200), 5)
        XCTAssertEqual(AdaptiveLayoutHelper.photoColumnCount(for: 1440), 5)
    }

    func testCollectionColumnCountAdaptsToContainerWidth() {
        XCTAssertEqual(AdaptiveLayoutHelper.collectionColumnCount(for: 393), 1)
        XCTAssertEqual(AdaptiveLayoutHelper.collectionColumnCount(for: 599), 1)
        XCTAssertEqual(AdaptiveLayoutHelper.collectionColumnCount(for: 600), 2)
        XCTAssertEqual(AdaptiveLayoutHelper.collectionColumnCount(for: 959), 2)
        XCTAssertEqual(AdaptiveLayoutHelper.collectionColumnCount(for: 960), 3)
        XCTAssertEqual(AdaptiveLayoutHelper.collectionColumnCount(for: 1280), 3)
    }

    func testCalculateItemWidthPxUsesContainerWidthAndDisplayScale() {
        let scale = AdaptiveLayoutHelper.displayScale()
        let narrowPx = AdaptiveLayoutHelper.calculateItemWidthPx(containerWidth: 393, columnCount: 2)
        let widePx = AdaptiveLayoutHelper.calculateItemWidthPx(containerWidth: 1024, columnCount: 4)
        XCTAssertEqual(narrowPx, Int(((393.0 - 24.0) / 2.0) * scale))
        XCTAssertEqual(widePx, Int(((1024.0 - 40.0) / 4.0) * scale))
        XCTAssertGreaterThan(widePx, narrowPx)
    }

    #if os(iOS)
    func testDefaultRegularColumnFallbackMatchesPortraitThreeColumns() {
        XCTAssertEqual(AdaptiveLayoutHelper.getColumnCount(containerWidth: 0, sizeClass: .regular), 3)
        XCTAssertEqual(AdaptiveLayoutHelper.getColumnCount(containerWidth: 0, sizeClass: .compact), 2)
    }
    #endif

    func testShortestColumnPartitioningBalancesMixedAspectRatiosAcrossThreeToFiveColumns() {
        let photos = UIPreviewFixtures.samplePhotos
        let maxSingleHeight = photos.map { AdaptiveLayoutHelper.normalizedPhotoHeight(for: $0) }.max() ?? 0

        for columnCount in 3...5 {
            let buckets = AdaptiveLayoutHelper.partitionPhotosIntoColumns(from: photos, totalColumns: columnCount)
            XCTAssertEqual(buckets.count, columnCount)

            let flattenedIDs = buckets.flatMap { $0.map(\.id) }
            XCTAssertEqual(Set(flattenedIDs), Set(photos.map(\.id)))
            XCTAssertEqual(flattenedIDs.count, photos.count)

            let columnHeights = buckets.map { bucket in
                bucket.reduce(CGFloat(0)) { partial, indexed in
                    partial + AdaptiveLayoutHelper.normalizedPhotoHeight(for: indexed.item)
                }
            }
            let minHeight = columnHeights.min() ?? 0
            let maxHeight = columnHeights.max() ?? 0
            XCTAssertLessThanOrEqual(
                maxHeight - minHeight,
                maxSingleHeight,
                "Expected balanced column heights for \(columnCount) columns, got \(columnHeights)")
        }
    }

    func testShortestColumnPartitioningPreservesPrefixStabilityOnPaginationAppend() {
        let pageOne = Array(UIPreviewFixtures.samplePhotos.prefix(10))
        let combinedPages = UIPreviewFixtures.samplePhotos

        for columnCount in 2...5 {
            let initialBuckets = AdaptiveLayoutHelper.partitionPhotosIntoColumns(from: pageOne, totalColumns: columnCount)
            let appendedBuckets = AdaptiveLayoutHelper.partitionPhotosIntoColumns(from: combinedPages, totalColumns: columnCount)

            XCTAssertEqual(initialBuckets.count, appendedBuckets.count)
            for colIndex in 0..<columnCount {
                let initialIDs = initialBuckets[colIndex].map(\.id)
                let appendedPrefixIDs = Array(appendedBuckets[colIndex].prefix(initialIDs.count).map(\.id))
                XCTAssertEqual(
                    appendedPrefixIDs,
                    initialIDs,
                    "Column \(colIndex) reshuffled existing items on pagination append for \(columnCount) columns")
            }
        }
    }

    func testPaginationThresholdTriggersAcrossColumnCounts() {
        XCTAssertFalse(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 0, totalCount: 0, columnCount: 3))
        XCTAssertFalse(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: -1, totalCount: 15, columnCount: 3))

        // 2 columns -> threshold = max(4, 4) = 4 -> triggers at index >= 11 for count 15
        XCTAssertFalse(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 10, totalCount: 15, columnCount: 2))
        XCTAssertTrue(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 11, totalCount: 15, columnCount: 2))

        // 3 columns -> threshold = max(4, 6) = 6 -> triggers at index >= 9 for count 15
        XCTAssertFalse(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 8, totalCount: 15, columnCount: 3))
        XCTAssertTrue(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 9, totalCount: 15, columnCount: 3))

        // 4 columns -> threshold = max(4, 8) = 8 -> triggers at index >= 7 for count 15
        XCTAssertFalse(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 6, totalCount: 15, columnCount: 4))
        XCTAssertTrue(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 7, totalCount: 15, columnCount: 4))

        // 5 columns -> threshold = max(4, 10) = 10 -> triggers at index >= 5 for count 15
        XCTAssertFalse(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 4, totalCount: 15, columnCount: 5))
        XCTAssertTrue(AdaptiveLayoutHelper.shouldTriggerPagination(currentIndex: 5, totalCount: 15, columnCount: 5))
    }

    func testChunkItemsPreservesGlobalIndicesAndHandlesBoundaries() {
        XCTAssertTrue(AdaptiveLayoutHelper.chunkItems(from: [Photo](), batchSize: 20, idOf: \.id).isEmpty)

        let photos = UIPreviewFixtures.samplePhotos
        let chunks = AdaptiveLayoutHelper.chunkItems(from: photos, batchSize: 7, idOf: \.id)
        XCTAssertEqual(chunks.count, 3)
        XCTAssertEqual(chunks[0].items.map(\.index), Array(0..<7))
        XCTAssertEqual(chunks[1].items.map(\.index), Array(7..<14))
        XCTAssertEqual(chunks[2].items.map(\.index), Array(14..<18))
    }

    func testClampedPhotoAspectRatioHandlesInvalidAndExtremeDimensions() {
        XCTAssertEqual(AdaptiveLayoutHelper.clampedPhotoAspectRatio(width: 0, height: 400), 1.0)
        XCTAssertEqual(AdaptiveLayoutHelper.clampedPhotoAspectRatio(width: 400, height: 0), 1.0)
        XCTAssertEqual(AdaptiveLayoutHelper.clampedPhotoAspectRatio(width: -100, height: 400), 1.0)
        XCTAssertEqual(AdaptiveLayoutHelper.clampedPhotoAspectRatio(width: 100, height: 10000), 0.4, accuracy: 0.0001)
        XCTAssertEqual(AdaptiveLayoutHelper.clampedPhotoAspectRatio(width: 10000, height: 100), 2.5, accuracy: 0.0001)
        XCTAssertEqual(AdaptiveLayoutHelper.clampedPhotoAspectRatio(width: 3000, height: 4000), 0.75, accuracy: 0.0001)
    }

    @MainActor
    func testFirstPhotoIDsByUsernameDeduplicatesUserHeroSources() {
        let photos = UIPreviewFixtures.samplePhotos
        let firstIDs = PhotoMasonryGrid<EmptyView>.firstPhotoIDsByUsername(from: photos)
        XCTAssertEqual(firstIDs, Set(["photo_1", "photo_2"]))

        let excludingClara = PhotoMasonryGrid<EmptyView>.firstPhotoIDsByUsername(
            from: photos,
            excluding: [UIPreviewFixtures.userOne.username])
        XCTAssertEqual(excludingClara, Set(["photo_2"]))
    }

    func testBalancedMasonryChunkingPreservesPrefixStabilityOnAppend() {
        let sixtyPhotos = Self.makeMultiPagePhotos(count: 60)
        let pageSizes = [15, 30, 45, 60]

        for columnCount in 2...5 {
            var previousChunks: [AdaptiveLayoutHelper.MasonryChunk<Photo>] = []
            for size in pageSizes {
                let currentChunks = AdaptiveLayoutHelper.chunkPhotosForMasonry(
                    from: Array(sixtyPhotos.prefix(size)),
                    totalColumns: columnCount)

                XCTAssertEqual(currentChunks.flatMap { $0.items.map(\.index) }, Array(0..<size))

                if !previousChunks.isEmpty {
                    XCTAssertGreaterThanOrEqual(currentChunks.count, previousChunks.count)
                    for chunkIdx in 0..<(previousChunks.count - 1) {
                        XCTAssertEqual(
                            currentChunks[chunkIdx].items.map(\.id),
                            previousChunks[chunkIdx].items.map(\.id),
                            "Completed chunk \(chunkIdx) changed on append to \(size) for \(columnCount) columns")
                    }
                    let lastPrevIndex = previousChunks.count - 1
                    let prevLastIDs = previousChunks[lastPrevIndex].items.map(\.id)
                    let currPrefixIDs = Array(currentChunks[lastPrevIndex].items.prefix(prevLastIDs.count).map(\.id))
                    XCTAssertEqual(
                        currPrefixIDs,
                        prevLastIDs,
                        "Trailing chunk \(lastPrevIndex) reshuffled on append to \(size) for \(columnCount) columns")
                }

                previousChunks = currentChunks
            }
        }
    }

    func testComputeMasonryFramesProducesNonOverlappingBalancedGeometry() {
        let photos = Self.makeMultiPagePhotos(count: 45)
        let spacing: CGFloat = 8

        for columnCount in 2...5 {
            let width = CGFloat(columnCount) * 260
            let chunks = AdaptiveLayoutHelper.chunkPhotosForMasonry(from: photos, totalColumns: columnCount)
            XCTAssertGreaterThanOrEqual(chunks.count, 2, "Expected multiple chunks for 45 photos")

            let columnWidth = (width - spacing * CGFloat(columnCount - 1)) / CGFloat(columnCount)
            for chunk in chunks {
                let heights = chunk.items.map { indexed in
                    columnWidth / AdaptiveLayoutHelper.clampedPhotoAspectRatio(
                        width: Int(indexed.item.width),
                        height: Int(indexed.item.height))
                }
                let layout = AdaptiveLayoutHelper.computeMasonryFrames(
                    itemHeights: heights,
                    width: width,
                    columns: columnCount,
                    spacing: spacing)

                XCTAssertEqual(layout.frames.count, chunk.items.count)
                XCTAssertGreaterThan(layout.totalHeight, 0)

                for i in 0..<layout.frames.count {
                    let frame = layout.frames[i]
                    XCTAssertGreaterThanOrEqual(frame.minX, -0.01)
                    XCTAssertLessThanOrEqual(frame.maxX, width + 0.01)
                    XCTAssertGreaterThanOrEqual(frame.minY, -0.01)
                    XCTAssertLessThanOrEqual(frame.maxY, layout.totalHeight + 0.01)
                    for j in (i + 1)..<layout.frames.count {
                        XCTAssertFalse(
                            frame.intersects(layout.frames[j]),
                            "Frames \(i) and \(j) overlapped in \(columnCount)-column masonry")
                    }
                }
            }
        }
    }

    @MainActor
    func testPhotoMasonryGridPaginationRespectsViewportVisibility() {
        guard #available(iOS 18.0, macOS 15.0, *) else { return }

        let pageOne = Array(UIPreviewFixtures.samplePhotos.prefix(15))

        // On compact phone viewport (393x852, 2 cols), items 11...14 sit below the fold -> must NOT over-fetch.
        var compactLoadCount = 0
        let compactView = ScrollView {
            PhotoMasonryGrid(
                photos: pageOne,
                onLoadMore: { compactLoadCount += 1 },
                cardContent: { indexed, _, _ in
                    Color.blue
                        .aspectRatio(
                            AdaptiveLayoutHelper.clampedPhotoAspectRatio(
                                width: Int(indexed.item.width),
                                height: Int(indexed.item.height)),
                            contentMode: .fit)
                })
                .padding(.horizontal, 8)
        }
        .environment(\.containerWidth, 392)
        hostAndSettle(compactView, size: CGSize(width: 393, height: 852))
        XCTAssertEqual(
            compactLoadCount,
            0,
            "Offscreen threshold cards in Chunk 0 must not trigger pagination on initial phone render")

        // On wide 5-column viewport (1280x800), threshold cards 5...14 ARE visible -> must trigger pagination.
        var wideLoadCount = 0
        let wideView = ScrollView {
            PhotoMasonryGrid(
                photos: pageOne,
                onLoadMore: { wideLoadCount += 1 },
                cardContent: { indexed, _, _ in
                    Color.blue
                        .aspectRatio(
                            AdaptiveLayoutHelper.clampedPhotoAspectRatio(
                                width: Int(indexed.item.width),
                                height: Int(indexed.item.height)),
                            contentMode: .fit)
                })
                .padding(.horizontal, 8)
        }
        .environment(\.containerWidth, 1280)
        hostAndSettle(wideView, size: CGSize(width: 1280, height: 800))
        XCTAssertGreaterThan(
            wideLoadCount,
            0,
            "Visible threshold cards on a 5-column viewport must trigger next-page loading")
    }

    private static func makeMultiPagePhotos(count: Int) -> [Photo] {
        let base = UIPreviewFixtures.samplePhotos
        return (0..<count).map { idx in
            let template = base[idx % base.count]
            return Photo(
                id: "multi_photo_\(idx)",
                createdAt: template.createdAt,
                width: template.width,
                height: template.height,
                color: template.color,
                blurHash: template.blurHash,
                description: template.descriptionText,
                altDescription: template.altDescription,
                urls: template.urls,
                user: template.user,
                links: template.links,
                exif: nil,
                location: nil,
                tags: nil)
        }
    }

    @MainActor
    private func hostAndSettle(_ view: some View, size: CGSize) {
        #if os(iOS)
        let controller = UIHostingController(rootView: view)
        let windowScene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first
        let window = if let windowScene {
            UIWindow(windowScene: windowScene)
        } else {
            UIWindow(frame: CGRect(origin: .zero, size: size))
        }
        window.frame = CGRect(origin: .zero, size: size)
        window.rootViewController = controller
        window.makeKeyAndVisible()
        controller.view.frame = window.bounds
        controller.view.setNeedsLayout()
        controller.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.35))
        window.isHidden = true
        window.rootViewController = nil
        #elseif os(macOS)
        let hostingView = NSHostingView(rootView: view)
        hostingView.frame = NSRect(origin: .zero, size: size)
        let window = NSWindow(
            contentRect: NSRect(origin: .zero, size: size),
            styleMask: [.titled, .closable, .resizable],
            backing: .buffered,
            defer: false)
        window.contentView = hostingView
        window.orderFront(nil)
        hostingView.layoutSubtreeIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.35))
        window.orderOut(nil)
        #endif
    }
}
