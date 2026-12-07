import AppIntents
import Foundation
import WidgetKit
import WidgetShared

struct RefreshDailyPhotoIntent: AppIntent {
    static var title: LocalizedStringResource = "Refresh Daily Photo"
    static var description = IntentDescription("Fetches a new random photo from Unsplash.")

    func perform() async throws -> some IntentResult {
        let dateKey = DailyPhotoDateHelper.localDateKey()
        let store = DailyPhotoUserDefaultsStore.standard
        let cache = if let cached = store.loadCache() {
            DailyPhotoCache.Entry(photoJson: cached.photoJson, dateKey: cached.dateKey)
        } else {
            DailyPhotoCache.Empty.shared
        }

        let result = try await WidgetMetroHelper.shared.resolveDailyPhoto(
            localDateKey: dateKey,
            cache: cache,
            forceRefresh: true)

        if let success = result as? DailyPhotoResult.Success {
            store.save(photoJson: success.photoJson, dateKey: success.localDateKey)
        }

        WidgetCenter.shared.reloadTimelines(ofKind: DailyPhotoWidgetConstants.widgetKind)
        return .result()
    }
}
