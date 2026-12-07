# Daily Random-Photo Home Screen Widget — Cross-Platform Feasibility & Architecture Evaluation

* **Status:** Completed
* **Date:** 2026-12-04
* **Source:** Internal product & architecture feasibility exploration
* **Target Platforms:** Android (`minSdk 29`, `targetSdk 37`, `androidApp`), iOS (`17.0+`, `iosApp`), macOS (`14.0+`, `macosApp`)
* **Scope:** Daily random-photo home screen/desktop widgets with manual force-refresh and `imagefeed://photo/{id}` deep linking across shared KMP (`:core-model`, `:core-network`, new `:shared-widget`), Android (`androidApp/**`, `AndroidManifest.xml`, `gradle/libs.versions.toml`, `proguard-rules.pro`), and Apple (`iosApp/project.yml`, `iosApp/iosApp/**`, new `iosApp/WidgetExtension/**`, `scripts/ui-snapshot.sh`, `swiftlint` configuration).
* **Child Specs:** [`101`](../../archive/101_cross_platform_photo_deep_linking.md) (cross-platform deep linking), [`102`](../../archive/102_shared_widget_lite_kmp_module.md) (lite `:shared-widget` KMP module) — Wave 1, parallel; [`103`](../../archive/103_android_daily_photo_glance_widget.md) (Android Glance widget), [`104`](../../archive/104_apple_widgetkit_daily_photo_widget.md) (Apple WidgetKit iOS/macOS) — Wave 2, parallel (depends on `101`, `102`)

---

## 1. Executive Summary & Confirmed Product Decisions

Adding a daily random-image home screen/desktop widget across **Android**, **iOS**, and **macOS** is feasible on this codebase because `GET photos/random` ([`FeedApiClient.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/data/FeedApiClient.kt)), `ixid`-safe CDN sizing ([`Photo.kt`](../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/Photo.kt)), `BuildKonfig.UNSPLASH_API_KEY` injection ([`HttpClientFactory.kt`](../../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/HttpClientFactory.kt)), and ID-only Photo Details loading ([`PhotoDetailsViewModel.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt)) already exist.

### Confirmed Product & Architectural Decisions
* **Target Platforms:** All three platforms are in scope for v1 — **Android**, **iOS**, and **macOS** (Desktop / Notification Center).
* **Shared DTOs via "Lite" KMP Graph (`:shared-widget`):** Rather than duplicating Unsplash DTOs in Swift or linking the heavy full `:shared` umbrella (Room + native `sqlite-bundled` + 6 features), introduce a dedicated **lite KMP module (`:shared-widget`)** backed by its own Metro `@DependencyGraph` (`WidgetGraph`).
* **V1 Feature Scope:** Zero-configuration random photo refreshed once per local day, plus an interactive **force-refresh button** on the widget. Topic, query, and orientation preferences will follow in a later iteration.
* **Android Deep-Link Tab Behavior:** Opening `imagefeed://photo/{id}` from a widget switches the root tab to **Feed** (`AppRoute.Feed`) and pushes `PhotoDetails` onto the Feed navigation stack.

### Platform Feasibility Matrix

| Platform | Widget Framework | Daily Scheduling | Interactive Force-Refresh | Deep-Link Routing (`imagefeed://photo/{id}`) | Relative Complexity |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **Android** (`androidApp`, SDK 29–37) | Jetpack Glance (`glance-appwidget` + `glance-material3`) | WorkManager `PeriodicWorkRequest` (24h, `NetworkType.CONNECTED`) + `OneTimeWorkRequest` | `actionRunCallback<RefreshDailyPhotoAction>()` enqueuing expedited `OneTimeWorkRequest` | `MainActivity` (`singleTop`, `ACTION_VIEW`) → switch to `AppRoute.Feed` → push `PhotoDetails` | **Medium** |
| **iOS** (`iosApp`, iOS 17.0+) | WidgetKit + SwiftUI (`iosAppWidgetExtension`) | `TimelineProvider` policy `.after(nextLocalMidnight)` (+ 1h error backoff) | `AppIntents` `Button(intent: RefreshDailyPhotoIntent())` calling `WidgetMetroHelper` | `ContentView` `.onOpenURL` → select `.photos` → dismiss iOS 17 hero overlay if open → push `AppRoute.photo(id:)` | **Medium–Large** |
| **macOS** (`macosApp`, macOS 14.0+) | WidgetKit + SwiftUI (`macosAppWidgetExtension`, shared Swift sources) | `TimelineProvider` policy `.after(nextLocalMidnight)` (+ 1h error backoff) | `AppIntents` `Button(intent: RefreshDailyPhotoIntent())` calling `WidgetMetroHelper` | `MacOSContentView` `.onOpenURL` + lifted `photosPath` + `WindowGroup.handlesExternalEvents` | **Medium–Large** |

---

## 2. Unsplash API Compliance & Domain Constraints

Per [`wiki/business-rules.md`](../../wiki/business-rules.md), widget rendering and background fetches must preserve all Unsplash API and repository invariants:

1. **Metadata-Only Persistence (Zero Persistent Image Disk Cache):**
   * Persist only serialized `Photo` JSON metadata and `localDateKey` (`YYYY-MM-DD`). Never write image files to disk for widget rendering.
   * **Audit Gap Found in [`ImageFeedApplication.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/ImageFeedApplication.kt#L30-L41):** `newImageLoader` does not currently call `.diskCache(null)` on Coil 3's `ImageLoader.Builder`. Explicitly add `.diskCache(null)` in `ImageFeedApplication.kt` and `.diskCachePolicy(CachePolicy.DISABLED)` on widget image requests so zero Unsplash image bytes hit disk.
2. **`ixid` Preservation & Retina Scaling:**
   * Always generate widget image URLs through `PhotoUrls.getOptimalUrl(targetWidthPx, quality)` so query transformations keep `ixid` intact while bounding pixel dimensions.
3. **Prominent Photographer Attribution & Referral Links:**
   * Display `photo.user.name` on every widget family/size (Small, Medium, Large).
   * On Apple Medium and Large widgets, SwiftUI `Link(destination:)` may optionally link attribution with `?utm_source=ImageFeedApp&utm_medium=referral` while tapping the photo uses `imagefeed://photo/{id}` (Small widgets only support `.widgetURL`).
4. **No Download Tracking on Display:**
   * Never call `PhotoDownloadTracker.trackDownload` when fetching or rendering a widget photo.
5. **Quota Protection & Error Fallback:**
   * Multiple widget instances on a device share a single daily metadata record (1 scheduled API request/day/device), staying well within Unsplash's 50 req/hr demo quota.
   * Guard the interactive **force-refresh** button with a short cooldown / in-flight lock (5–10s) to prevent accidental quota exhaustion from repeated taps.
   * On offline, timeout, or HTTP 403/rate-limit errors, keep displaying the previously persisted `Photo` metadata rather than clearing the widget.

---

## 3. Shared "Lite" KMP Architecture Evaluation (`:shared-widget`)

### 3.1 Architecture Options Evaluated

| Option | Approach | Pros | Cons / Risks | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **A. Link Full `:shared`** | Link existing `shared.framework` (`ApplicationGraph`) into widget targets | Zero new Gradle modules; reuses `BuildKonfig` | Bundles Room + native `sqlite-bundled`, `:core-mvi`, `NavigationPreviewCache`, and all 6 `:feature-*` modules; duplicates static binary in `.appex` or requires dynamic framework refactor; high risk against WidgetKit ~30 MB RAM limit | **Rejected** |
| **B. Native Swift `URLSession`** | Duplicate `Photo` DTO + `getOptimalUrl` + `photos/random` call in Swift | Tiny extension footprint (< 10 MB RAM) | Duplicates KMP DTOs, query-sanitizing logic, error mapping, and requires `.xcconfig` secret plumbing outside KMP `BuildKonfig` | **Rejected** (per user preference to reuse KMP DTOs) |
| **C. Lite `:shared-widget` Graph** | Dedicated slim KMP module depending only on `:core-model` + `:core-network` with separate `WidgetGraph` | **Zero DTO duplication**; reuses `BuildKonfig.UNSPLASH_API_KEY`, `createUnsplashHttpClient()`, and `AppError`; excludes Room/`sqlite-bundled` and all 6 feature modules on both Apple and Android | Still includes K/N runtime + Ktor Darwin + `kotlinx.serialization` (~3–8 MB baseline); requires parallel Xcode/Gradle build coordination and peak RSS benchmarking | **Selected** |

### 3.2 Module Boundaries & Graph Isolation

Inspection of [`settings.gradle.kts`](../../settings.gradle.kts), [`core/model/build.gradle.kts`](../../core/model/build.gradle.kts), [`core/network/build.gradle.kts`](../../core/network/build.gradle.kts), and [`shared/build.gradle.kts`](../../shared/build.gradle.kts) confirms a clean split:
* `:core-model` depends only on `kotlinx-serialization-json`.
* `:core-network` depends only on `:core-model`, Ktor (`core`, `content-negotiation`, `json`, `logging`, `okhttp`/`darwin`), `kotlinx-coroutines-core`, and generated `BuildKonfig.UNSPLASH_API_KEY`.
* **Shared Endpoint Extraction:** [`FeedApiClient.getRandomPhotos`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/data/FeedApiClient.kt#L23-L33) is currently `internal` in `:feature-feed`. Extract a small `RandomPhotoApi` (`GET photos/random`) into `:core-network` so both `:feature-feed` and `:shared-widget` share the exact network implementation.
* **Separate Metro Graph (`WidgetGraph` / `WidgetMetroHelper`):** Unlike [`Metro.kt`](../../shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt) (`ApplicationGraph`), `:shared-widget`'s `WidgetGraph` wires only `HttpClient`, `RandomPhotoApi`, and `DailyPhotoCoordinator`.
  * **Android benefit:** Background Glance/WorkManager wakeups initialize only `WidgetGraph` and never spin up `ApplicationGraph`, Room (`FavoritesDatabase`), or feature ViewModels.
  * **Apple output:** Compiles to `WidgetShared.framework` (`isStatic = true`, exporting `:core-model`), linked exclusively by the iOS and macOS WidgetKit extensions while `iosApp` and `macosApp` continue linking `shared.framework`.

### 3.3 `DailyPhotoCoordinator` & Date Primitives

* **No `kotlinx-datetime` Dependency:** [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml) contains no date library; the only clock helper is `internal expect fun currentTimeMillis(): Long` in [`FavoritesDatabase.kt`](../../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.kt#L23).
* **Platform `localDateKey` Input:** Pass `localDateKey: String` (`YYYY-MM-DD`, computed from `java.time.LocalDate.now()` on Android `minSdk = 29` and `Calendar.current` on Apple) into `DailyPhotoCoordinator` rather than adding a datetime library dependency just for calendar day comparison.
* **Contract:** `DailyPhotoCoordinator.resolveDailyPhoto(localDateKey: String, cachedJson: String?, cachedDateKey: String?, forceRefresh: Boolean)` checks staleness (`!forceRefresh && cachedDateKey == localDateKey && validCachedPhoto != null`), fetches 1 random photo when stale or forced, enforces a cooldown/in-flight guard on `forceRefresh`, and returns a sealed `DailyPhotoResult` (fresh or cached `Photo`, serialized JSON to persist, or typed `AppError`).
* **Database untouched:** [`FavoritesDatabase`](../../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.kt#L10-L14) remains at `version = 1`.

### 3.4 Lite Framework Risks & Watch-Outs

1. **WidgetKit ~30 MB Jetsam Limit:** Even without Room/SQLite, `WidgetShared.framework` includes the Kotlin/Native runtime, Ktor Darwin, and `kotlinx.serialization`. Empirical peak RSS profiling in Instruments/Xcode is required during Spec D, paired with strict `ImageIO` thumbnail downsampling (`CGImageSourceCreateThumbnailAtIndex`).
2. **Concurrent Gradle Runs in Xcode:** [`iosApp/project.yml`](../../iosApp/project.yml#L32-L64) invokes `:shared:embedAndSignAppleFrameworkForXcode` for `iosApp`/`macosApp`, while widget targets will invoke `:shared-widget:embedAndSignAppleFrameworkForXcode`. Gradle daemon locking handles concurrent invocations safely, though clean builds will serialize framework compilation.

---

## 4. Platform-by-Platform Technical Analysis

### 4.1 Cross-Platform Deep Linking (`imagefeed://photo/{id}`)

No deep-link routing currently exists on any platform.

* **ID Validation (Security):** [`PhotoDetailsApiClient.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/PhotoDetailsApiClient.kt#L12) interpolates `client.get("photos/$id")` directly. Incoming `photoId` values from `imagefeed://photo/{id}` must pass strict regex validation (`^[A-Za-z0-9_-]{1,64}$`) on every platform before routing.
* **Android:**
  * Set `android:launchMode="singleTop"` and add an `ACTION_VIEW` `<intent-filter>` (`scheme="imagefeed"`, `host="photo"`) on `MainActivity` in [`AndroidManifest.xml`](../../androidApp/src/main/AndroidManifest.xml#L21-L29).
  * Parse and validate the URI in [`MainActivity.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt#L93-L133) inside `onCreate` (only when `savedInstanceState == null` to avoid replay on config change) and `onNewIntent`.
  * Store pending `photoId` in Compose state and consume it in a `LaunchedEffect` via [`Navigator.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/navigation/Navigator.kt#L17-L45): **switch top-level tab to `AppRoute.Feed`**, then navigate to `PhotoDetails(photoId)`.
* **iOS:**
  * Register `CFBundleURLTypes` (`imagefeed`) in [`iosApp/project.yml`](../../iosApp/project.yml).
  * Handle `.onOpenURL` in [`ContentView.swift`](../../iosApp/iosApp/App/ContentView.swift): validate `photoId`, switch `selectedTab` to `.photos`, **dismiss the iOS 17 `selectedPhotoForHero` overlay** ([`TabShells.swift`](../../iosApp/iosApp/Navigation/TabShells.swift#L36-L46)) if active (matching `onRandomPhotoWillPresent`), and append `AppRoute.photo(id:)` to `photosPath`.
* **macOS:**
  * Lift `photosPath` state into [`MacOSContentView.swift`](../../iosApp/iosApp/App/MacOSContentView.swift#L60) (which currently instantiates `PhotosFeedTabView` without a `path` binding) and handle `.onOpenURL`.
  * Configure `.handlesExternalEvents(matching: Set(arrayOf("photo")))` (and URL-event matching) on the root `WindowGroup` in [`iOSApp.swift`](../../iosApp/iosApp/App/iOSApp.swift#L9) so clicking a macOS widget reuses the existing main window instead of spawning a duplicate window.

### 4.2 Android (Jetpack Glance + WorkManager)

* **Dependencies ([`gradle/libs.versions.toml`](../../gradle/libs.versions.toml)):** `androidx.glance:glance-appwidget`, `androidx.glance:glance-material3`, `androidx.glance:glance-appwidget-preview`, and `androidx.work:work-runtime-ktx`.
* **Module Placement:** [`UiPackageBoundaryTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/UiPackageBoundaryTest.kt#L36-L64) enforces package rules on `androidApp` root and `features/`. Place widget classes in a dedicated `com.example.imagefeed.android.widget` package inside `:androidApp` (compliant with `UiPackageBoundaryTest`) or a new `:android-feature-widget` module.
* **WorkManager & Interactive Force-Refresh:**
  * `DailyPhotoWidgetWorker` (`CoroutineWorker`) fetches metadata via `WidgetMetroHelper`, stores `(photoJson, localDateKey)` in Glance `PreferencesGlanceStateDefinition`, and calls `widget.updateAll(context)`.
  * Schedule a 24h `PeriodicWorkRequest` (`NetworkType.CONNECTED`, `ExistingPeriodicWorkPolicy.KEEP`) plus an expedited `OneTimeWorkRequest` on first widget placement, retry, or force-refresh tap via `actionRunCallback<RefreshDailyPhotoAction>()`.
* **Bitmap Lifecycle & Binder Limit (Critical):**
  * `PreferencesGlanceStateDefinition` only stores primitive preferences—not `Bitmap` instances. After process death or reboot, `GlanceAppWidget.provideGlance` must re-load the image from the persisted `Photo.urls` via `SingletonImageLoader.get(context)` so image bytes are never cached on disk.
  * RemoteViews IPC enforces a ~1 MB `TransactionTooLargeException` limit (`800×800` `ARGB_8888` = 2.56 MB, which crashes). Configure Coil widget requests with `.allowHardware(false)`, `.allowRgb565(true)`, `.diskCachePolicy(CachePolicy.DISABLED)`, and bounded pixel dimensions (e.g., `<= 512×512`, ~500 KB).
* **Manifest, R8 & Localization:** Register `DailyPhotoWidgetReceiver` + `res/xml/daily_photo_widget_info.xml` in `AndroidManifest.xml`, verify R8 release shrinking against [`androidApp/proguard-rules.pro`](../../androidApp/proguard-rules.pro), and add localized strings to `strings.xml`.

### 4.3 Apple WidgetKit (iOS 17+ & macOS 14+)

* **XcodeGen Targets ([`iosApp/project.yml`](../../iosApp/project.yml)):**
  * Add `iosAppWidgetExtension` (`type: app-extension`, `platform: iOS`, `deploymentTarget: "17.0"`, embedded in `iosApp`) and `macosAppWidgetExtension` (`type: app-extension`, `platform: macOS`, `deploymentTarget: "14.0"`, embedded in `macosApp`).
  * Share one Swift source directory (`iosApp/WidgetExtension/`) using `#if os(iOS)` / `#elseif os(macOS)` where needed, and add a pre-build script compiling `:shared-widget:embedAndSignAppleFrameworkForXcode`.
* **Timeline, Interactive Refresh & Rendering:**
  * `TimelineProvider` calls `WidgetMetroHelper` with `Calendar.current` `localDateKey`, persists `(photoJson, localDateKey)` in extension `UserDefaults.standard`, downloads/downsamples the `getOptimalUrl` image via `ImageIO` (`CGImageSourceCreateThumbnailAtIndex`) without disk caching, and sets `.after(nextLocalMidnight)` (with 1h backoff on error).
  * Interactive refresh button uses `AppIntents` (`Button(intent: RefreshDailyPhotoIntent())`) invoking `WidgetMetroHelper` with `forceRefresh = true`.
  * Support offline `placeholder(in:)`, `getSnapshot(in:)`, `.containerBackground(for: .widget)`, `.widgetRenderingMode` (StandBy / tinted / desktop desaturated modes), and a widget-target `Localizable.xcstrings`.
* **App Groups Deferred:** V1 skips App Groups because all widget instances share the extension's `UserDefaults.standard` and widget taps deep-link via `imagefeed://photo/{id}`, avoiding Apple Developer Team provisioning friction.
* **Signing, Sandbox & Verification Tooling:**
  * [`iosApp/project.yml`](../../iosApp/project.yml#L25-L28) currently sets `CODE_SIGNING_ALLOWED: NO`. CLI/CI test and snapshot runs in [`scripts/ui-snapshot.sh`](../../scripts/ui-snapshot.sh#L107-L157) must continue compiling with `CODE_SIGNING_ALLOWED=NO`, while macOS Desktop widget registration locally requires App Sandbox entitlements (`com.apple.security.app-sandbox` + `com.apple.security.network.client`) and signing (ad-hoc `-` or a development team).
  * Update the `swiftlint lint` target paths in [`.agents/skills/verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md#L44) to include `iosApp/WidgetExtension`.

---

## 5. Decomposed Child Specifications & Wave Ordering

| Wave | Child Spec | Size | Depends On | Disjoint Ownership Scope |
| :---: | :--- | :---: | :---: | :--- |
| **1** | [`101` — Cross-Platform Photo Deep Linking](../../archive/101_cross_platform_photo_deep_linking.md) | `Small` | — | `AndroidManifest.xml`, `MainActivity.kt`, `DeepLinkParser.kt`, `iosApp/project.yml` (URL types), `ContentView.swift`, `MacOSContentView.swift`, `iOSApp.swift`, `TabShells.swift`, `DeepLinkParser.swift` |
| **1** | [`102` — Lite KMP Widget Module (`:shared-widget`)](../../archive/102_shared_widget_lite_kmp_module.md) | `Small–Medium` | — | `settings.gradle.kts`, `core/network/**` (`RandomPhotoApi`), `feature/feed/**` (reuse `RandomPhotoApi`), `shared-widget/**` (`WidgetGraph`, `DailyPhotoCoordinator`, `WidgetShared.framework`, `commonTest`) |
| **2** | [`103` — Android Daily Random-Photo Glance Widget](../../archive/103_android_daily_photo_glance_widget.md) | `Medium` | [`101`](../../archive/101_cross_platform_photo_deep_linking.md), [`102`](../../archive/102_shared_widget_lite_kmp_module.md) | `gradle/libs.versions.toml`, `androidApp/build.gradle.kts`, `ImageFeedApplication.kt` (`.diskCache(null)`), `androidApp/**` (`widget/`, `res/xml/`, `strings.xml`, `AndroidManifest.xml` receiver, `proguard-rules.pro`) |
| **2** | [`104` — Apple WidgetKit Daily Random-Photo Widget (iOS & macOS)](../../archive/104_apple_widgetkit_daily_photo_widget.md) | `Medium–Large` | [`101`](../../archive/101_cross_platform_photo_deep_linking.md), [`102`](../../archive/102_shared_widget_lite_kmp_module.md) | `iosApp/project.yml` (widget extension targets + entitlements), `iosApp/WidgetExtension/**`, `iosApp/iosAppTests/**`, `scripts/ui-snapshot.sh`, `.agents/skills/verification-and-linting/SKILL.md` |

---

## 6. Open Questions / Verification Gates Before Implementation

1. **Empirical WidgetKit Memory Profiling:** Measure actual peak RSS of linking `WidgetShared.framework` inside `iosAppWidgetExtension` / `macosAppWidgetExtension` via Xcode / Instruments during Spec D to confirm headroom under WidgetKit's ~30 MB jetsam limit.
2. **Apple Signing Strategy for Local Desktop / Device Testing:** Confirm whether local macOS Desktop widget testing will use ad-hoc signing (`CODE_SIGN_IDENTITY: "-"`) or a local `DEVELOPMENT_TEAM` override while preserving `CODE_SIGNING_ALLOWED=NO` for CI and `scripts/ui-snapshot.sh`.
