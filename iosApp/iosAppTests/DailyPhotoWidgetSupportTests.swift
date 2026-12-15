import CoreGraphics
import ImageIO
import UniformTypeIdentifiers
import XCTest

final class DailyPhotoWidgetSupportTests: XCTestCase {
    func testLocalDateKeyFormatsZeroPaddedYYYYMMDD() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(secondsFromGMT: 0))

        let components = DateComponents(year: 2026, month: 3, day: 7, hour: 15, minute: 42)
        let date = try XCTUnwrap(calendar.date(from: components))

        XCTAssertEqual(DailyPhotoDateHelper.localDateKey(for: date, calendar: calendar), "2026-03-07")
    }

    func testNextLocalMidnightReturnsStartOfFollowingDay() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(secondsFromGMT: -3 * 3600))

        let components = DateComponents(year: 2026, month: 12, day: 31, hour: 23, minute: 15, second: 30)
        let date = try XCTUnwrap(calendar.date(from: components))

        let nextMidnight = DailyPhotoDateHelper.nextLocalMidnight(after: date, calendar: calendar)
        let expectedComponents = DateComponents(year: 2027, month: 1, day: 1, hour: 0, minute: 0, second: 0)
        let expected = try XCTUnwrap(calendar.date(from: expectedComponents))

        XCTAssertEqual(nextMidnight, expected)
    }

    func testErrorRetryDateAddsOneHourBackoff() {
        let now = Date(timeIntervalSince1970: 1700000000)
        let retry = DailyPhotoDateHelper.errorRetryDate(after: now)

        XCTAssertEqual(retry.timeIntervalSince(now), 3600, accuracy: 0.001)
    }

    func testUserDefaultsStorePersistsOnlyMetadataAndPreservesOnRead() throws {
        let suiteName = "DailyPhotoWidgetSupportTests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        addTeardownBlock {
            UserDefaults(suiteName: suiteName)?.removePersistentDomain(forName: suiteName)
        }

        let store = DailyPhotoUserDefaultsStore(userDefaults: defaults)
        XCTAssertNil(store.loadCache())

        store.save(photoJson: "{\"id\":\"abc\"}", dateKey: "2026-12-07")
        let loaded = store.loadCache()
        XCTAssertEqual(loaded, DailyPhotoCacheEntry(photoJson: "{\"id\":\"abc\"}", dateKey: "2026-12-07"))
    }

    func testDeepLinkValidatesPhotoIdAndAppendsReferralParams() {
        XCTAssertEqual(
            DailyPhotoDeepLink.photoURL(for: "abc_123-XYZ")?.absoluteString,
            "imagefeed://photo/abc_123-XYZ")
        XCTAssertNil(DailyPhotoDeepLink.photoURL(for: "../secret"))
        XCTAssertNil(DailyPhotoDeepLink.photoURL(for: ""))

        let referral = DailyPhotoDeepLink.photographerReferralURL(baseUrlString: "https://unsplash.com/@jane")
        XCTAssertEqual(
            referral?.absoluteString,
            "https://unsplash.com/@jane?utm_source=ImageFeedApp&utm_medium=referral")

        let replacedReferral = DailyPhotoDeepLink.photographerReferralURL(
            baseUrlString: "https://unsplash.com/@jane?foo=bar&utm_source=old")
        XCTAssertEqual(
            replacedReferral?.absoluteString,
            "https://unsplash.com/@jane?foo=bar&utm_source=ImageFeedApp&utm_medium=referral")

        XCTAssertNil(DailyPhotoDeepLink.photographerReferralURL(baseUrlString: ""))
        XCTAssertNil(DailyPhotoDeepLink.photographerReferralURL(baseUrlString: "/relative/path"))
        XCTAssertNil(DailyPhotoDeepLink.photographerReferralURL(baseUrlString: "javascript:alert(1)"))
    }

    func testTargetPixelSizeRespectsDisplayScaleAndBounds() {
        XCTAssertEqual(
            WidgetImageLoader.targetPixelSize(for: CGSize(width: 170, height: 170), displayScale: 3.0),
            510)
        XCTAssertEqual(
            WidgetImageLoader.targetPixelSize(for: CGSize(width: 10, height: 10), displayScale: 1.0),
            64)
        XCTAssertEqual(
            WidgetImageLoader.targetPixelSize(for: CGSize(width: 1000, height: 1000), displayScale: 3.0),
            1600)
    }

    func testEphemeralSessionDisablesDiskAndMemoryUrlCache() {
        let config = WidgetImageLoader.ephemeralSession.configuration
        XCTAssertNil(config.urlCache)
        XCTAssertEqual(config.requestCachePolicy, .reloadIgnoringLocalCacheData)
    }

    func testDownsampleImageDataReducesLargeImageToMaxPixelSize() throws {
        let largeData = try makeSolidPNGData(width: 800, height: 600)
        let downsampled = try XCTUnwrap(WidgetImageLoader.downsampleImageData(largeData, maxPixelSize: 200))

        XCTAssertLessThanOrEqual(max(downsampled.width, downsampled.height), 200)
        XCTAssertGreaterThan(downsampled.width, 0)
        XCTAssertGreaterThan(downsampled.height, 0)
        XCTAssertNil(WidgetImageLoader.downsampleImageData(Data(), maxPixelSize: 200))
    }

    private func makeSolidPNGData(width: Int, height: Int) throws -> Data {
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let context = CGContext(
            data: nil,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: width * 4,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else {
            throw NSError(domain: "DailyPhotoWidgetSupportTests", code: 1)
        }
        context.setFillColor(red: 0.2, green: 0.5, blue: 0.8, alpha: 1.0)
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        let cgImage = try XCTUnwrap(context.makeImage())

        let mutableData = NSMutableData()
        let destination = try XCTUnwrap(
            CGImageDestinationCreateWithData(mutableData, UTType.png.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(destination, cgImage, nil)
        XCTAssertTrue(CGImageDestinationFinalize(destination))
        return mutableData as Data
    }
}
