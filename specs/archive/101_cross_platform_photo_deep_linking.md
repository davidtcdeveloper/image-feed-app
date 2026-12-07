# 101 — Cross-Platform Photo Deep Linking (`imagefeed://photo/{id}`)

* **Status:** Implemented (Final)
* **Parent Research:** [`daily_random_photo_home_widget.md`](../researches/daily_random_photo_home_widget.md)
* **Wave:** 1 (parallel with 102)
* **Depends On:** None
* **Disjoint Ownership:** `androidApp/src/main/AndroidManifest.xml` (`MainActivity` `launchMode` + `<intent-filter>`), `androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt`, `androidApp/src/main/java/com/example/imagefeed/android/navigation/DeepLinkParser.kt` *(new)*, `androidApp/src/test/**`, `iosApp/project.yml` (`CFBundleURLTypes` on `iosApp` & `macosApp`), `iosApp/iosApp/App/iOSApp.swift`, `iosApp/iosApp/App/ContentView.swift`, `iosApp/iosApp/App/MacOSContentView.swift`, `iosApp/iosApp/Navigation/TabShells.swift`, `iosApp/iosApp/Navigation/DeepLinkParser.swift` *(new)*, `iosApp/iosAppTests/**` *(additive merge points if Specs `99`/`100` run concurrently: `AndroidManifest.xml`, `iosApp/project.yml`, `iOSApp.swift`)*

## Overview / Problem
No `imagefeed://` deep-link routing exists on Android, iOS, or macOS. Introduce strict, validated `imagefeed://photo/{id}` deep linking across all three platforms so external entry points (including home/desktop widgets in Specs `103` and `104`) navigate directly to `PhotoDetails` without risking path-traversal or endpoint injection in `PhotoDetailsApiClient.get("photos/$id")`.

## Architecture / Workstreams
1. **Strict URI & `photoId` Validation Contract (Android + Apple)**:
   * Accept only `scheme == "imagefeed"` (case-insensitive), `host == "photo"` (case-insensitive), and a single path segment matching `^[A-Za-z0-9_-]{1,64}$`. Silently ignore missing/blank IDs, extra path segments, traversal segments (`..`, `/`), or invalid characters without crashing or mutating navigation state.
   * **Android (`DeepLinkParser.kt`)**: Place in `androidApp/src/main/java/com/example/imagefeed/android/navigation/DeepLinkParser.kt` (compliant with `UiPackageBoundaryTest`, which restricts root package files to `ImageFeedApplication.kt` and `MainActivity.kt`). Expose a pure Kotlin `parsePhotoId(scheme: String?, host: String?, pathSegments: List<String>): String?` helper so JVM `testDebugUnitTest` runs without mocking `android.net.Uri`, plus an `Intent`/`Uri` convenience overload for `MainActivity`.
   * **Apple (`DeepLinkParser.swift`)**: Place in `iosApp/iosApp/Navigation/DeepLinkParser.swift` parsing `URL` into `AppRoute` / validated `photoId` (`String?`), testable directly from `iosAppTests` and `macosAppTests`.
2. **Android Deep-Link Routing (`AndroidManifest.xml`, `MainActivity.kt`, `Navigator.kt`)**:
   * Set `android:launchMode="singleTop"` and add an `ACTION_VIEW` `<intent-filter>` (`CATEGORY_DEFAULT`, `CATEGORY_BROWSABLE`, `android:scheme="imagefeed"`, `android:host="photo"`) on `.MainActivity` in `AndroidManifest.xml`. (Does not collide with Spec `100`'s `PhotoDetailActivity`, which is `exported="false"` with no `<intent-filter>`.)
   * In `MainActivity`, extract pending `photoId` in `onCreate` **only when `savedInstanceState == null`** (preventing replay on configuration changes) and in `onNewIntent(intent)` (calling `setIntent(intent)`). Wrap pending requests with a monotonic nonce `(photoId, nonce)` in Compose state so tapping a deep link for the same `photoId` twice still triggers navigation.
   * In `MainAppShell`, consume the pending deep-link request in `LaunchedEffect`: switch the top-level tab via `navigator.navigate(AppRoute.Feed)`, push `navigator.navigate(AppRoute.PhotoDetails(photoId))`, and clear the pending request.
3. **iOS & macOS URL Scheme & Routing (`iosApp/project.yml`, `iOSApp.swift`, `ContentView.swift`, `MacOSContentView.swift`, `TabShells.swift`)**:
   * Register `CFBundleURLTypes` (`CFBundleURLSchemes: ["imagefeed"]`, `CFBundleURLName: "com.example.imagefeed.deeplink"`) on **both** `iosApp` and `macosApp` targets in `iosApp/project.yml` while preserving existing `Info.plist` generation settings; verify both built `.app/Info.plist` files via `plutil -p`.
   * **iOS (`ContentView.swift`, `TabShells.swift`)**: Handle `.onOpenURL` in `ContentView`: validate `photoId`, set `selectedTab = .photos`, dismiss any active iOS 17 `selectedPhotoForHero` overlay in `PhotosFeedTabView` (via a dismiss trigger/nonce mirroring `onRandomPhotoWillPresent`), and append `AppRoute.photo(id: photoId)` onto `$photosPath`.
   * **macOS (`MacOSContentView.swift`, `iOSApp.swift`)**: Lift `@State private var photosPath = NavigationPath()` into `MacOSContentView` and pass `path: $photosPath` to `PhotosFeedTabView`; handle `.onOpenURL` by validating `photoId`, setting `selection = .photos`, and pushing `AppRoute.photo(id: photoId)` onto `$photosPath`. Apply `#if os(macOS)` `.handlesExternalEvents(matching: Set(arrayLiteral: "photo"))` on the root `WindowGroup` and `.handlesExternalEvents(preferring: Set(arrayLiteral: "photo"), allowing: Set(arrayLiteral: "photo"))` on `rootView` so clicking a widget reuses the existing main window instead of spawning a duplicate window (remaining isolated from Spec `99`'s secondary `WindowGroup(id: "photo-detail", for: String.self)`).

## Target Files
* `androidApp/src/main/AndroidManifest.xml`
* `androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/navigation/DeepLinkParser.kt` *(new)*
* `androidApp/src/test/java/com/example/imagefeed/android/navigation/DeepLinkParserTest.kt` *(new)*
* `iosApp/project.yml` (and regenerated `iosApp/iosApp.xcodeproj`)
* `iosApp/iosApp/App/iOSApp.swift`
* `iosApp/iosApp/App/ContentView.swift`
* `iosApp/iosApp/App/MacOSContentView.swift`
* `iosApp/iosApp/Navigation/TabShells.swift`
* `iosApp/iosApp/Navigation/DeepLinkParser.swift` *(new)*
* `iosApp/iosAppTests/DeepLinkParserTests.swift` *(new)*

## Wiki Impact
[Design Systems & Navigation](../../wiki/design-systems-and-navigation.md) (document `imagefeed://photo/{id}` deep-link routing contract and tab-switch behavior across Android, iOS, and macOS).

## Skill Impact
None.

## Acceptance Criteria
- [x] `imagefeed://photo/{id}` accepts valid IDs matching `^[A-Za-z0-9_-]{1,64}$` and silently ignores invalid schemes, hosts, multi-segment paths, traversal payloads, and oversized/blank IDs on Android, iOS, and macOS.
- [x] Android: cold-start and `singleTop` warm `onNewIntent` deep links switch to `AppRoute.Feed` and push `AppRoute.PhotoDetails(photoId)`; configuration changes do not replay consumed deep links.
- [x] iOS: `.onOpenURL` selects `.photos`, dismisses any active iOS 17 `selectedPhotoForHero` overlay, and pushes `AppRoute.photo(id:)` onto `$photosPath`.
- [x] macOS: `.onOpenURL` selects `.photos` and pushes `AppRoute.photo(id:)` onto lifted `$photosPath` in the existing main `WindowGroup` without opening a duplicate window.
- [x] Built `iosApp.app/Info.plist` and `macosApp.app/Contents/Info.plist` both contain `CFBundleURLTypes` for `imagefeed`; zero compiler or linter warnings.

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :androidApp:testDebugUnitTest :androidApp:assembleDebug :androidApp:compileDebugAndroidTestKotlin :androidApp:ktlintCheck :androidApp:detekt` — **PASSED** (0 errors; 0 ktlint/detekt violations).
  * `ANDROID_HOME="$HOME/Library/Android/sdk" xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO` — **PASSED** (`macosAppTests`: 31 tests, 0 failures).
  * `ANDROID_HOME="$HOME/Library/Android/sdk" xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,name=iPhone 17' -only-testing:iosAppTests test CODE_SIGNING_ALLOWED=NO` — **PASSED** (`iosAppTests`: 31 tests, 0 failures).
  * `plutil -p` on built `macosApp.app/Contents/Info.plist` and `iosApp.app/Info.plist` — **PASSED** (both contain `CFBundleURLTypes` with `CFBundleURLName = "com.example.imagefeed.deeplink"` and `CFBundleURLSchemes = ["imagefeed"]`).
  * `swiftformat --lint .` (0/48 files require formatting) and `swiftlint` on all modified/created Swift files (0 violations) — **PASSED**.
* **Unverified / Gaps**:
  * Live runtime deep-link dispatch (`adb shell am start -a android.intent.action.VIEW -d "imagefeed://photo/<id>"`, `xcrun simctl openurl booted "imagefeed://photo/<id>"`, and `open "imagefeed://photo/<id>"` on macOS) and macOS `.handlesExternalEvents` single-window reuse were verified by code inspection and not executed on a running device/simulator.
  * Android `Uri`/`Intent` wrapper lines (`DeepLinkParser.parsePhotoId(Uri?)` / `parsePhotoId(Intent?)`) are verified via compilation; JVM unit tests cover `parsePhotoId` and `parsePhotoIdFromEncodedPath` without Robolectric.
  * iOS 17 `#unavailable(iOS 18.0)` hero overlay dismissal runtime path (only iOS 27.2 simulator runtime is available locally).

## Verification Plan
* **Unit Tests**: JVM unit tests for `DeepLinkParser` and `Navigator` Feed-tab switch + `PhotoDetails` push (`./gradlew :androidApp:testDebugUnitTest`); Swift unit tests for `DeepLinkParser` in both `iosAppTests` and `macosAppTests`.
* **Platform Builds & Linters**: `./gradlew :androidApp:assembleDebug :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt`; `xcodegen generate --spec iosApp/project.yml`, `xcodebuild` build + test for `iosApp` and `macosApp` (verifying `CFBundleURLTypes` via `plutil -p`), `swiftformat --lint .`, and `swiftlint` per `.agents/skills/verification-and-linting/SKILL.md`.
* **Manual Deep-Link Check**: Verify cold/warm routing via `adb shell am start -a android.intent.action.VIEW -d "imagefeed://photo/<id>"`, `xcrun simctl openurl booted "imagefeed://photo/<id>"`, and `open "imagefeed://photo/<id>"` on macOS.
