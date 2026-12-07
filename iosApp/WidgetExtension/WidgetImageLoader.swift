import CoreGraphics
import Foundation
import ImageIO

enum WidgetImageLoader {
    private static let maxPixelDimension = 1600
    private static let minPixelDimension = 64

    static let ephemeralSession: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.urlCache = nil
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.timeoutIntervalForRequest = 15
        configuration.timeoutIntervalForResource = 20
        return URLSession(configuration: configuration)
    }()

    static func targetPixelSize(for widgetSize: CGSize, displayScale: CGFloat) -> Int {
        let safeScale = max(1.0, displayScale)
        let maxPointEdge = max(widgetSize.width, widgetSize.height)
        let scaledPixels = Int(ceil(maxPointEdge * safeScale))
        return min(max(scaledPixels, minPixelDimension), maxPixelDimension)
    }

    static func downsampleImageData(_ data: Data, maxPixelSize: Int) -> CGImage? {
        guard !data.isEmpty else {
            return nil
        }
        let sourceOptions: [CFString: Any] = [
            kCGImageSourceShouldCache: false,
        ]
        guard let imageSource = CGImageSourceCreateWithData(data as CFData, sourceOptions as CFDictionary) else {
            return nil
        }
        let boundedSize = max(1, maxPixelSize)
        let thumbnailOptions: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: boundedSize,
        ]
        return CGImageSourceCreateThumbnailAtIndex(imageSource, 0, thumbnailOptions as CFDictionary)
    }

    static func fetchDownsampledImage(from urlString: String, maxPixelSize: Int) async -> CGImage? {
        guard let url = URL(string: urlString) else {
            return nil
        }
        do {
            let (data, response) = try await ephemeralSession.data(from: url)
            if let httpResponse = response as? HTTPURLResponse, !(200...299).contains(httpResponse.statusCode) {
                return nil
            }
            return downsampleImageData(data, maxPixelSize: maxPixelSize)
        } catch {
            return nil
        }
    }
}
