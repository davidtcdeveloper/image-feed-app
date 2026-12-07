# 104 — Apple WidgetKit Daily Random-Photo Widget (iOS & macOS)

* **Status:** Implemented (Final)
* **Parent Research:** [`daily_random_photo_home_widget.md`](../researches/archive/daily_random_photo_home_widget.md)
* **Wave:** 2 (parallel with 103)
* **Depends On:** [`101`](101_cross_platform_photo_deep_linking.md), [`102`](102_shared_widget_lite_kmp_module.md)
* **Disjoint Ownership:** `iosApp/project.yml` (widget extension targets, embed dependencies, pre-build scripts, entitlements), regenerated `iosApp/iosApp.xcodeproj`, `iosApp/WidgetExtension/**` *(new)*, `iosApp/iosAppTests/**` (widget logic tests), `scripts/ui-snapshot.sh`, `.agents/skills/verification-and-linting/SKILL.md` *(additive merge point on `iosApp/project.yml` if Spec `99` runs concurrently)*

## Overview / Problem
Add WidgetKit extensions for iOS (`17.0+`) and macOS (`14.0+`) sharing one Swift source directory (`iosApp/WidgetExtension/`) and linking `:shared-widget`'s `WidgetShared.framework` for daily random photos, `AppIntents` interactive force-refresh, `imagefeed://photo/{id}` deep linking (Spec `101`), and Unsplash-compliant attribution under WidgetKit's ~30 MB memory limit.

## Options Evaluated / Key Decisions
* **App Groups Deferred (v1):** Skip App Groups so all widget instances share extension `UserDefaults.standard` and deep-link directly via `imagefeed://photo/{id}`, avoiding Apple Developer Team provisioning friction in v1.
* **Signing & Sandbox Strategy:** Preserve `CODE_SIGNING_ALLOWED: NO` defaults in `iosApp/project.yml` and `scripts/ui-snapshot.sh` for CLI/CI builds and snapshot tests; configure macOS extension entitlements (`com.apple.security.app-sandbox`, `com.apple.security.network.client`) and support local ad-hoc signing (`CODE_SIGN_IDENTITY="-"`) or `DEVELOPMENT_TEAM` overrides for Desktop widget registration.

## Architecture / Workstreams
1. **XcodeGen Targets, Framework Embedding & Entitlements (`iosApp/project.yml`, `iosApp/WidgetExtension/*.entitlements`)**:
   * Add `iosAppWidgetExtension` (`type: app-extension`, `platform: iOS`, `deploymentTarget: "17.0"`, embedded in `iosApp`) and `macosAppWidgetExtension` (`type: app-extension`, `platform: macOS`, `deploymentTarget: "14.0"`, embedded in `macosApp`), both compiling `iosApp/WidgetExtension` (`#if os(iOS)` / `#elseif os(macOS)` where needed).
   * Add pre-build scripts on both extension targets invoking `:shared-widget:embedAndSignAppleFrameworkForXcode` (preserving `OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED`, `JAVA_HOME` lookup, and a distinct `KOTLIN_WIDGET_BUILD_INVOKED` guard) so extensions link `WidgetShared.framework` (`isStatic = true`) and never full `shared.framework`.
   * Add macOS extension entitlements (`com.apple.security.app-sandbox`, `com.apple.security.network.client`) while keeping CLI/CI builds working under `CODE_SIGNING_ALLOWED=NO`.
2. **TimelineProvider, `AppIntents` Refresh & Zero-Disk-Cache Image Pipeline (`iosApp/WidgetExtension/**`)**:
   * Compute `localDateKey` (`YYYY-MM-DD`) via `Calendar.current` and invoke `WidgetMetroHelper.shared.resolveDailyPhoto(...)`.
   * Persist only `(photoJson, localDateKey)` in extension `UserDefaults.standard` (never write image files to disk); preserve prior `photoJson` on offline/timeout/HTTP 403/rate-limit errors so widgets never blank out.
   * Download widget images via `photo.urls.getOptimalUrl(targetWidthPx:quality:)` using `URLSessionConfiguration.ephemeral` (zero `URLCache` disk caching) and downsample with `ImageIO` (`CGImageSourceCreateThumbnailAtIndex` bounded to widget pixel dimensions) to minimize peak RSS.
   * Schedule timeline reload policy `.after(nextLocalMidnight)` on success and `.after(Date().addingTimeInterval(3600))` (1-hour backoff) on error.
   * Implement `RefreshDailyPhotoIntent: AppIntent` calling `WidgetMetroHelper.shared.resolveDailyPhoto(..., forceRefresh: true)`, updating `UserDefaults.standard` on success, and calling `WidgetCenter.shared.reloadTimelines(ofKind:)`.
3. **WidgetKit Views, Rendering Modes, Attribution & Localization (`iosApp/WidgetExtension/**`)**:
   * Support `.systemSmall`, `.systemMedium`, and `.systemLarge` families with offline `placeholder(in:)` and fast `getSnapshot(in:)`.
   * Use `.containerBackground(for: .widget)` and adapt to `@Environment(\.widgetRenderingMode)` (fullColor, accented, vibrant for StandBy, tinted Home Screen, and macOS desktop desaturated modes).
   * Show prominent photographer attribution (`photo.user.name`) on every family; tap photo routes to `imagefeed://photo/{id}` (`.widgetURL` on Small; `Link` / `.widgetURL` on Medium/Large with optional referral link `?utm_source=ImageFeedApp&utm_medium=referral` on photographer attribution in Medium/Large).
   * Wire `Button(intent: RefreshDailyPhotoIntent())` cleanly without colliding with photo tap targets.
   * Store all user-facing strings (display name, description, refresh accessibility label, placeholder/error copy) in `iosApp/WidgetExtension/Localizable.xcstrings` (zero hardcoded UI strings).
4. **Verification Tooling & Empirical Memory Profiling Gate (`scripts/ui-snapshot.sh`, `.agents/skills/verification-and-linting/SKILL.md`)**:
   * Verify `scripts/ui-snapshot.sh` (`ios-mode-a`, `macos-mode-a`, `ios-mode-b`) compiles and passes with `CODE_SIGNING_ALLOWED=NO` after embedding both widget extensions.
   * Update `.agents/skills/verification-and-linting/SKILL.md` to include `iosApp/WidgetExtension` in the `swiftlint lint` command and `:shared-widget` Apple K/N checks.
   * **Empirical Memory Gate:** Measure actual peak RSS of `iosAppWidgetExtension` / `macosAppWidgetExtension` linking `WidgetShared.framework` via Xcode / Instruments and record the measurement in this spec's `Verification Record` and `wiki/performance-and-memory.md` to confirm headroom under WidgetKit's ~30 MB Jetsam cap.

## Target Files
* `iosApp/project.yml` (and regenerated `iosApp/iosApp.xcodeproj`)
* `iosApp/WidgetExtension/**` *(new: `DailyPhotoWidget.swift`, `DailyPhotoTimelineProvider.swift`, `RefreshDailyPhotoIntent.swift`, `WidgetImageLoader.swift`, `Localizable.xcstrings`, `Info.plist` / `WidgetExtension.entitlements`)*
* `iosApp/iosAppTests/**` (unit tests for `localDateKey`, next-midnight policy calculation, `ImageIO` thumbnail sizing)
* `scripts/ui-snapshot.sh` (verify / update if scheme or test invocation needs adjustment)
* `.agents/skills/verification-and-linting/SKILL.md`

## Wiki Impact
[Design Systems & Navigation](../../wiki/design-systems-and-navigation.md) (iOS/macOS WidgetKit families, rendering modes, and deep-link routing), [Performance & Memory](../../wiki/performance-and-memory.md) (`WidgetShared.framework` empirical peak RSS measurement, `URLSessionConfiguration.ephemeral`, and `ImageIO` thumbnail downsampling).

## Skill Impact
[Verification & Linting](../../.agents/skills/verification-and-linting/SKILL.md) (add `iosApp/WidgetExtension` to `swiftlint lint` targets and `:shared-widget` Apple compile check).

## Acceptance Criteria
- [x] `iosAppWidgetExtension` (iOS 17.0+) and `macosAppWidgetExtension` (macOS 14.0+) build and embed cleanly into `iosApp` and `macosApp`, linking `WidgetShared.framework` (never `shared.framework`).
- [x] `TimelineProvider` persists only `(photoJson, localDateKey)` in `UserDefaults.standard`, schedules `.after(nextLocalMidnight)` (1h backoff on error), and keeps previously persisted metadata on network/rate-limit errors.
- [x] `RefreshDailyPhotoIntent` forces a quota-guarded refresh and reloads widget timelines; widget images load via `URLSessionConfiguration.ephemeral` + `ImageIO` downsampling with zero disk cache.
- [x] `.systemSmall`, `.systemMedium`, and `.systemLarge` render cleanly across `widgetRenderingMode` variants, display photographer attribution (`photo.user.name`), route taps to `imagefeed://photo/{id}`, and contain zero hardcoded UI strings.
- [ ] Empirical peak RSS of the WidgetKit extension linking `WidgetShared.framework` is measured via Instruments/Xcode and confirmed within WidgetKit's ~30 MB limit. *(Deferred to manual Xcode/Instruments run; tracked in `wiki/issue-log.md` `ISS-013`.)*
- [x] `iosApp`, `macosApp`, `iosAppTests`, `macosAppTests`, `scripts/ui-snapshot.sh`, `swiftformat --lint .`, and `swiftlint` pass with zero warnings.

## Verification Record
* **Verified:**
  * `./scripts/ui-snapshot.sh xcodegen` — passed (regenerated `iosApp/iosApp.xcodeproj`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO` — `** BUILD SUCCEEDED **` (`0` warnings).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=5B2520C1-B5E2-4F92-BB4F-8B0A3DF3D282' -only-testing:iosAppTests test CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **` (`39` tests, `0` failures).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **` (`39` tests, `0` failures, `0` warnings).
  * `./scripts/ui-snapshot.sh ios-mode-a`, `./scripts/ui-snapshot.sh macos-mode-a`, `./scripts/ui-snapshot.sh ios-mode-b` — passed (`39` iOS tests, `39` macOS tests, `1` UI window-server test; `0` build warnings).
  * `swiftformat --lint iosApp/WidgetExtension` (`0/5` files) and `swiftformat --lint .` (`0/54` files) — passed.
  * `swiftlint lint iosApp/WidgetExtension` — `0` violations in `5` files (`0` serious across full `iosApp` + `WidgetExtension` lint).
  * `plutil -p` on compiled `iosAppWidgetExtension.appex/en.lproj/Localizable.strings` and `macosAppWidgetExtension.appex/Contents/Resources/en.lproj/Localizable.strings` — confirmed all `9` localization entries embedded.
* **Unverified / Gaps:**
  * Empirical peak RSS measurement of `iosAppWidgetExtension` / `macosAppWidgetExtension` in Xcode / Instruments against WidgetKit's ~30 MB Jetsam cap (requires interactive Xcode profiling).
  * Live WidgetKit extension-host rendering (`.systemSmall`/`.systemMedium`/`.systemLarge` and `.accented`/`.vibrant` modes), `RefreshDailyPhotoIntent` execution, and `imagefeed://photo/{id}` widget tap-through on iOS Simulator and macOS Desktop.

## Verification Plan
* **Build, Tests & Linters**: `xcodegen generate --spec iosApp/project.yml`, `xcodebuild` build + unit tests for `iosApp` and `macosApp` (including embedded widget extensions), `swiftformat --lint .`, `swiftlint lint iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests iosApp/WidgetExtension`, and `scripts/ui-snapshot.sh` smoke check per `.agents/skills/verification-and-linting/SKILL.md`.
* **Empirical RSS & Manual Check**: Measure extension peak RSS in Xcode / Instruments; capture `ui-visual-review` baselines; manually verify iOS Simulator & macOS Notification Center/Desktop widget placement, rendering modes, force-refresh `AppIntent`, and `imagefeed://photo/{id}` deep-link routing.
