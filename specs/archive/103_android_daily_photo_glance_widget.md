# 103 — Android Daily Random-Photo Glance Widget

* **Status:** Implemented (Final)
* **Parent Research:** [`daily_random_photo_home_widget.md`](../researches/daily_random_photo_home_widget.md)
* **Wave:** 2 (parallel with 104)
* **Depends On:** [`101`](101_cross_platform_photo_deep_linking.md), [`102`](102_shared_widget_lite_kmp_module.md)
* **Disjoint Ownership:** `gradle/libs.versions.toml` (Glance & WorkManager entries), `androidApp/build.gradle.kts`, `androidApp/src/main/AndroidManifest.xml` (widget receiver), `androidApp/src/main/java/com/example/imagefeed/android/ImageFeedApplication.kt` (`.diskCache(null)`), `androidApp/src/main/java/com/example/imagefeed/android/widget/**` *(new)*, `androidApp/src/main/res/xml/daily_photo_widget_info.xml` *(new)*, `androidApp/src/main/res/values/strings.xml`, `androidApp/proguard-rules.pro`, `androidApp/src/test/java/com/example/imagefeed/android/widget/**` *(new)*

## Overview / Problem
Implement an Android home screen daily random-photo widget using Jetpack Glance and WorkManager backed by `:shared-widget` (`WidgetMetroHelper`), supporting responsive sizes, interactive force-refresh, `imagefeed://photo/{id}` deep linking (Spec `101`), prominent photographer attribution, and strict zero-disk-cache Unsplash compliance.

## Architecture / Workstreams
1. **Dependencies & Coil Zero-Disk-Cache Audit Fix (`gradle/libs.versions.toml`, `androidApp/build.gradle.kts`, `ImageFeedApplication.kt`)**:
   * Add `androidx.glance:glance-appwidget`, `androidx.glance:glance-material3`, `androidx.glance:glance-appwidget-preview`, and `androidx.work:work-runtime-ktx` to `gradle/libs.versions.toml` (choosing stable releases compatible with Kotlin `2.4.21`, AGP `9.4.1`, `compileSdk 37`) and add them plus `implementation(project(":shared-widget"))` to `androidApp/build.gradle.kts`.
   * Close the Unsplash compliance gap in `ImageFeedApplication.newImageLoader`: explicitly call `.diskCache(null)` on Coil 3's `ImageLoader.Builder` so no image bytes hit disk anywhere in the app process.
2. **Glance State, WorkManager Scheduling & Manifest (`androidApp/src/main/java/com/example/imagefeed/android/widget/**`, `AndroidManifest.xml`, `res/xml/daily_photo_widget_info.xml`)**:
   * Place all Android widget classes in `com.example.imagefeed.android.widget` (preserving `UiPackageBoundaryTest` constraints).
   * Store only `photoJson`, `localDateKey` (`YYYY-MM-DD` via `java.time.LocalDate.now()`), and lightweight status flags in Glance `PreferencesGlanceStateDefinition`—never `Bitmap` instances or image file paths.
   * Implement `DailyPhotoWidgetWorker` (`CoroutineWorker`) calling `WidgetMetroHelper.resolveDailyPhoto(...)` (**never** `MetroHelper` / `ApplicationGraph` / Room), writing updated preferences across all placed widget IDs (1 API request/day/device), and invoking `DailyPhotoGlanceWidget().updateAll(context)`. Retain the last valid `photoJson` on API/network failures so the widget never blanks out.
   * Implement `DailyPhotoWidgetScheduler` enqueuing a 24-hour `PeriodicWorkRequest` (`NetworkType.CONNECTED`, `ExistingPeriodicWorkPolicy.KEEP`) on `DailyPhotoWidgetReceiver.onEnabled`, plus an expedited `OneTimeWorkRequest` (`forceRefresh = false` on initial placement/retry; `forceRefresh = true` via `RefreshDailyPhotoAction`).
   * Register `DailyPhotoWidgetReceiver` (`APPWIDGET_UPDATE`) and `res/xml/daily_photo_widget_info.xml` (horizontal/vertical resizing, update period `0` delegated to WorkManager, localized description) in `AndroidManifest.xml`.
3. **Glance UI, Binder-Safe Bitmap Pipeline & Deep Linking (`DailyPhotoGlanceWidget.kt`, `RefreshDailyPhotoAction.kt`, `strings.xml`)**:
   * In `DailyPhotoGlanceWidget.provideGlance`, decode persisted `photoJson` via `WidgetMetroHelper.decodeCachedPhoto(...)` and load the bitmap on demand via `SingletonImageLoader.get(context)` so widgets recover cleanly after process death or reboot without disk caching.
   * **RemoteViews IPC Binder Guard**: Configure Coil `ImageRequest` using `photo.urls.getOptimalUrl(targetWidthPx, quality)` with `.diskCachePolicy(CachePolicy.DISABLED)`, `.allowHardware(false)`, `.allowRgb565(true)`, and bounded pixel dimensions `<= 512×512` (~500 KB max) so RemoteViews IPC never triggers `TransactionTooLargeException` (~1 MB binder cap).
   * Support responsive Small, Medium, and Large widget layouts (`SizeMode.Responsive`), displaying prominent photographer attribution (`photo.user.name`), loading/error fallback states (preserving prior photo on refresh errors), tapping the photo surface to launch `Intent(Intent.ACTION_VIEW, Uri.parse("imagefeed://photo/${photo.id}"))`, and an interactive refresh button wired to `actionRunCallback<RefreshDailyPhotoAction>()` enqueuing `forceRefresh = true`.
   * Add all widget display names, descriptions, refresh accessibility labels, and fallback copy to `androidApp/src/main/res/values/strings.xml` (zero hardcoded UI strings).
4. **R8 / ProGuard Verification (`androidApp/proguard-rules.pro`)**:
   * Add keep rules required for `DailyPhotoWidgetReceiver`, `DailyPhotoWidgetWorker`, `RefreshDailyPhotoAction`, and `com.example.imagefeed.widget.**`, and verify minified release/benchmark compilation (`:androidApp:assembleBenchmark`).

## Target Files
* `gradle/libs.versions.toml`
* `androidApp/build.gradle.kts`
* `androidApp/proguard-rules.pro`
* `androidApp/src/main/AndroidManifest.xml`
* `androidApp/src/main/java/com/example/imagefeed/android/ImageFeedApplication.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/widget/DailyPhotoGlanceWidget.kt` *(new)*
* `androidApp/src/main/java/com/example/imagefeed/android/widget/DailyPhotoWidgetReceiver.kt` *(new)*
* `androidApp/src/main/java/com/example/imagefeed/android/widget/DailyPhotoWidgetScheduler.kt` *(new)*
* `androidApp/src/main/java/com/example/imagefeed/android/widget/DailyPhotoWidgetWorker.kt` *(new)*
* `androidApp/src/main/java/com/example/imagefeed/android/widget/RefreshDailyPhotoAction.kt` *(new)*
* `androidApp/src/main/res/xml/daily_photo_widget_info.xml` *(new)*
* `androidApp/src/main/res/values/strings.xml`
* `androidApp/src/test/java/com/example/imagefeed/android/widget/**` *(new)*

## Wiki Impact
[Design Systems & Navigation](../../wiki/design-systems-and-navigation.md) (Android Glance widget layouts and deep-link trigger), [Performance & Memory](../../wiki/performance-and-memory.md) (`ImageFeedApplication` `.diskCache(null)`, Glance `RGB_565` `<= 512×512` RemoteViews binder ceiling, and isolated `WidgetGraph` worker memory).

## Skill Impact
None.

## Acceptance Criteria
- [x] `ImageFeedApplication.newImageLoader` sets `.diskCache(null)` and widget requests enforce `CachePolicy.DISABLED`, `allowHardware(false)`, `allowRgb565(true)`, and `<= 512×512` bounds.
- [x] `DailyPhotoWidgetWorker` calls `WidgetMetroHelper.resolveDailyPhoto(...)` without initializing `ApplicationGraph`/`FavoritesDatabase`, shares one daily record across all widget instances, and preserves existing photo metadata on errors.
- [x] Interactive refresh button dispatches `RefreshDailyPhotoAction` (`forceRefresh = true` expedited `OneTimeWorkRequest`), and tapping the photo launches `imagefeed://photo/{id}` into `MainActivity`.
- [x] Photographer attribution (`photo.user.name`) is displayed across Small, Medium, and Large sizes; zero hardcoded UI strings; `UiPackageBoundaryTest` passes.
- [x] Debug and R8-minified (`assembleBenchmark`) builds, unit tests, `ktlintCheck`, and `detekt` pass with zero warnings.

## Verification Plan
* **Unit Tests & Linters**: Unit tests for bitmap size/URL bounds, Glance state key mapping, and scheduler/worker logic (`./gradlew :androidApp:testDebugUnitTest :androidApp:assembleDebug :androidApp:assembleBenchmark :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt`).
* **Visual & Manual Check**: Capture Glance widget preview / `ui-visual-review` baselines; manually verify launcher placement, resizing across Small/Medium/Large, force-refresh, deep-link tap, and reboot/process-death image reload on an Android emulator or device.

## Verification Record
* **Verified**:
  * `./gradlew :androidApp:testDebugUnitTest :androidApp:assembleDebug :androidApp:assembleBenchmark :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt` — **PASSED** (11/11 tests in `DailyPhotoWidgetTest`, `UiPackageBoundaryTest`, R8 `benchmark` APK, `ktlintCheck`, `detekt` with zero findings in `widget/`).
  * `./gradlew :androidApp:compileDebugKotlin --rerun-tasks` — **PASSED** with zero Kotlin compiler warnings.
* **Unverified / Gaps**:
  * Live Glance `RemoteViews` rendering, `DailyPhotoWidgetWorker.doWork()` execution, launcher Small/Medium/Large resizing, `RefreshDailyPhotoAction` tap, `imagefeed://photo/{id}` launch, Dark Mode contrast, and process-death/reboot bitmap reload on a live Android emulator/device (`adb` unavailable in this environment).
