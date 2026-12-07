import Foundation

enum DailyPhotoWidgetConstants {
    static let widgetKind = "DailyPhotoWidget"
    static let photoJsonKey = "widget_daily_photo_json"
    static let dateKeyStorageKey = "widget_daily_photo_date_key"
    static let errorBackoffSeconds: TimeInterval = 3600
}

enum DailyPhotoDateHelper {
    static func localDateKey(for date: Date = Date(), calendar: Calendar = .current) -> String {
        let components = calendar.dateComponents([.year, .month, .day], from: date)
        let year = components.year ?? 1970
        let month = components.month ?? 1
        let day = components.day ?? 1
        return String(format: "%04d-%02d-%02d", year, month, day)
    }

    static func nextLocalMidnight(after date: Date = Date(), calendar: Calendar = .current) -> Date {
        let startOfDay = calendar.startOfDay(for: date)
        if let nextMidnight = calendar.date(byAdding: .day, value: 1, to: startOfDay) {
            return nextMidnight
        }
        return date.addingTimeInterval(86400)
    }

    static func errorRetryDate(after date: Date = Date()) -> Date {
        date.addingTimeInterval(DailyPhotoWidgetConstants.errorBackoffSeconds)
    }
}

struct DailyPhotoCacheEntry: Equatable, Sendable {
    let photoJson: String
    let dateKey: String
}

final class DailyPhotoUserDefaultsStore: @unchecked Sendable {
    static let standard = DailyPhotoUserDefaultsStore(userDefaults: .standard)

    private let userDefaults: UserDefaults

    init(userDefaults: UserDefaults) {
        self.userDefaults = userDefaults
    }

    func loadCache() -> DailyPhotoCacheEntry? {
        guard
            let photoJson = userDefaults.string(forKey: DailyPhotoWidgetConstants.photoJsonKey),
            !photoJson.isEmpty,
            let dateKey = userDefaults.string(forKey: DailyPhotoWidgetConstants.dateKeyStorageKey),
            !dateKey.isEmpty
        else {
            return nil
        }
        return DailyPhotoCacheEntry(photoJson: photoJson, dateKey: dateKey)
    }

    func save(photoJson: String, dateKey: String) {
        userDefaults.set(photoJson, forKey: DailyPhotoWidgetConstants.photoJsonKey)
        userDefaults.set(dateKey, forKey: DailyPhotoWidgetConstants.dateKeyStorageKey)
    }
}

enum DailyPhotoDeepLink {
    private static let photoIdPattern = "^[A-Za-z0-9_-]{1,64}$"

    static func photoURL(for photoId: String) -> URL? {
        guard photoId.range(of: photoIdPattern, options: .regularExpression) != nil else {
            return nil
        }
        return URL(string: "imagefeed://photo/\(photoId)")
    }

    static func photographerReferralURL(baseUrlString: String) -> URL? {
        guard
            var components = URLComponents(string: baseUrlString),
            let scheme = components.scheme?.lowercased(),
            scheme == "http" || scheme == "https",
            let host = components.host,
            !host.isEmpty
        else {
            return nil
        }
        var items = components.queryItems ?? []
        items.removeAll { $0.name == "utm_source" || $0.name == "utm_medium" }
        items.append(URLQueryItem(name: "utm_source", value: "ImageFeedApp"))
        items.append(URLQueryItem(name: "utm_medium", value: "referral"))
        components.queryItems = items
        return components.url
    }
}
