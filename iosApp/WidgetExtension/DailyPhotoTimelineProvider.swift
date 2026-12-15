import CoreGraphics
import CoreModel
import Foundation
import WidgetKit
import WidgetShared
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

struct DailyPhotoEntry: TimelineEntry {
    enum Content {
        case placeholder
        case loaded(photo: Photo, cgImage: CGImage)
        case photoOnly(photo: Photo)
        case unavailable
    }

    let date: Date
    let content: Content

    static func placeholder(at date: Date = Date()) -> DailyPhotoEntry {
        DailyPhotoEntry(date: date, content: .placeholder)
    }
}

struct DailyPhotoTimelineProvider: TimelineProvider {
    func placeholder(in _: Context) -> DailyPhotoEntry {
        DailyPhotoEntry.placeholder()
    }

    func getSnapshot(in context: Context, completion: @escaping (DailyPhotoEntry) -> Void) {
        if context.isPreview {
            if let cached = DailyPhotoUserDefaultsStore.standard.loadCache() {
                switch WidgetMetroHelper.shared.decodeCachedPhoto(cachedJson: cached.photoJson).sealedType() {
                case .success(let decoded):
                    completion(DailyPhotoEntry(date: Date(), content: .photoOnly(photo: decoded.value.photo)))
                    return
                case .empty, .invalid:
                    break
                }
            }
            completion(DailyPhotoEntry.placeholder())
            return
        }

        let displaySize = context.displaySize
        nonisolated(unsafe) let completionHandler = completion
        Task {
            let entry = await loadEntry(for: displaySize, date: Date()).entry
            completionHandler(entry)
        }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<DailyPhotoEntry>) -> Void) {
        let displaySize = context.displaySize
        let now = Date()
        nonisolated(unsafe) let completionHandler = completion
        Task {
            let outcome = await loadEntry(for: displaySize, date: now)
            let timeline = Timeline(entries: [outcome.entry], policy: .after(outcome.reloadDate))
            completionHandler(timeline)
        }
    }

    private func loadEntry(
        for displaySize: CGSize,
        date: Date) async -> (entry: DailyPhotoEntry, reloadDate: Date)
    {
        let dateKey = DailyPhotoDateHelper.localDateKey(for: date)
        let store = DailyPhotoUserDefaultsStore.standard
        let cache = if let cached = store.loadCache() {
            DailyPhotoCache.Entry(photoJson: cached.photoJson, dateKey: cached.dateKey)
        } else {
            DailyPhotoCache.Empty.shared
        }

        let maxPixelSize = WidgetImageLoader.targetPixelSize(
            for: displaySize,
            displayScale: currentDisplayScale())

        do {
            let result = try await WidgetMetroHelper.shared.resolveDailyPhoto(
                localDateKey: dateKey,
                cache: cache,
                forceRefresh: false)

            switch result.sealedType() {
            case .success(let success):
                let value = success.value
                store.save(photoJson: value.photoJson, dateKey: value.localDateKey)
                let entry = await makeEntry(for: value.photo, maxPixelSize: maxPixelSize, date: date)
                return (entry, DailyPhotoDateHelper.nextLocalMidnight(after: date))

            case .error(let errorResult):
                if let fallbackPhoto = errorResult.value.fallbackPhoto {
                    let entry = await makeEntry(for: fallbackPhoto, maxPixelSize: maxPixelSize, date: date)
                    return (entry, DailyPhotoDateHelper.errorRetryDate(after: date))
                }
                return (
                    DailyPhotoEntry(date: date, content: .unavailable),
                    DailyPhotoDateHelper.errorRetryDate(after: date))
            }
        } catch {
            if let cached = store.loadCache() {
                switch WidgetMetroHelper.shared.decodeCachedPhoto(cachedJson: cached.photoJson).sealedType() {
                case .success(let decoded):
                    let entry = DailyPhotoEntry(date: date, content: .photoOnly(photo: decoded.value.photo))
                    return (entry, DailyPhotoDateHelper.errorRetryDate(after: date))
                case .empty, .invalid:
                    break
                }
            }

            return (
                DailyPhotoEntry(date: date, content: .unavailable),
                DailyPhotoDateHelper.errorRetryDate(after: date))
        }
    }

    private func makeEntry(
        for photo: Photo,
        maxPixelSize: Int,
        date: Date) async -> DailyPhotoEntry
    {
        let imageUrl = photo.urls.getOptimalUrl(targetWidthPx: Int32(maxPixelSize), quality: 80)
        if let cgImage = await WidgetImageLoader.fetchDownsampledImage(
            from: imageUrl,
            maxPixelSize: maxPixelSize)
        {
            return DailyPhotoEntry(date: date, content: .loaded(photo: photo, cgImage: cgImage))
        }
        return DailyPhotoEntry(date: date, content: .photoOnly(photo: photo))
    }

    private func currentDisplayScale() -> CGFloat {
        #if os(iOS)
        let scale = UITraitCollection.current.displayScale
        return scale > 0 ? scale : 3.0
        #elseif os(macOS)
        return NSScreen.main?.backingScaleFactor ?? 2.0
        #else
        return 2.0
        #endif
    }
}
