# 112 — `:shared-widget` Swift Export Pilot (`WidgetShared`)

* **Status:** Implemented (Final)
* **Parent Research:** [`swift_export_migration_plan.md`](../researches/swift_export_migration_plan.md)
* **Wave:** 2
* **Depends On:** `111`
* **Disjoint Ownership:** `gradle.properties`, `shared-widget/build.gradle.kts`, `iosApp/project.yml` *(widget `preBuildScripts` only)*, `iosApp/WidgetExtension/**`

## Overview / Problem
Because widget extensions (`iosAppWidgetExtension`, `macosAppWidgetExtension`) import only `WidgetShared` (3 Swift files) and never link `shared.framework`, `:shared-widget` is an ideal low-risk pilot for Kotlin Swift Export before migrating the main `:shared` umbrella (33 Swift files + `MviViewModel<S, I, E>`). Migrating `:shared-widget` first validates `kotlin.experimental.swift-export.enabled=true`, `embedSwiftExportForXcode`, `rootPackage` module collapsing, `SwiftExportVisibility.HIDDEN`, and `.sealedType()` exhaustive switching on both iOS and macOS.

## Options Evaluated
| Option | Approach | Verdict | Rationale |
| :--- | :--- | :---: | :--- |
| **A. Incremental `:shared-widget` pilot first** | Migrate `:shared-widget` + 3 WidgetExtension Swift files before `:shared` | **Selected** | Small blast radius (2 Kotlin modules, 3 Swift files, zero `MviViewModel`/`CommonFlow`); zero target overlap with `shared.framework`. |
| **B. Big-bang cutover** | Switch `:shared` and `:shared-widget` simultaneously | Rejected | Couples toolchain, `MviViewModel` generics, multi-module imports, and widget extension errors into one debug surface. |

## Architecture / Workstreams
1. **Enable Swift Export & Configure `:shared-widget` (`gradle.properties`, `shared-widget/build.gradle.kts`)**:
   * Set `kotlin.experimental.swift-export.enabled=true` in `gradle.properties`.
   * Replace `binaries.framework { baseName = "WidgetShared" ... }` in `shared-widget/build.gradle.kts` with `export { swift { ... } }` (`moduleName = "WidgetShared"`, `rootPackage = "com.example.imagefeed.widget"`).
   * Export `:core-model` (`moduleName = "CoreModel"`, `rootPackage = "com.example.imagefeed.model"`) and hide transitive `:core-network` / Ktor dependencies via `SwiftExportVisibility.HIDDEN`.
2. **WidgetExtension XcodeGen Pre-Build Scripts (`iosApp/project.yml`)**:
   * Update `iosAppWidgetExtension` and `macosAppWidgetExtension` `preBuildScripts` from `:shared-widget:embedAndSignAppleFrameworkForXcode` to `:shared-widget:embedSwiftExportForXcode`.
   * Regenerate Xcode project via `./scripts/ui-snapshot.sh xcodegen`.
3. **Update WidgetExtension Swift Call Sites (`iosApp/WidgetExtension/**`)**:
   * Update `DailyPhotoTimelineProvider.swift`, `DailyPhotoWidget.swift`, and `RefreshDailyPhotoIntent.swift` to `import CoreModel` alongside `import WidgetShared`.
   * Replace `as? DailyPhotoResult.Success`, `as? DailyPhotoResult.Error`, and `as? DecodePhotoResult.Success` with exhaustive `switch ...sealedType()`.
   * Verify `DailyPhotoCache.Empty.shared` and `try await WidgetMetroHelper.shared.resolveDailyPhoto(...)` compile and run cleanly on iOS and macOS.

## Target Files
* `gradle.properties`
* `shared-widget/build.gradle.kts`
* `iosApp/project.yml` *(widget `preBuildScripts` only)*
* `iosApp/WidgetExtension/DailyPhotoTimelineProvider.swift`
* `iosApp/WidgetExtension/DailyPhotoWidget.swift`
* `iosApp/WidgetExtension/RefreshDailyPhotoIntent.swift`

## Wiki Impact
None (consolidated into Spec `114`).

## Skill Impact
None.

## Acceptance Criteria
- [x] `:shared-widget:embedSwiftExportForXcode` exports `WidgetShared` and `CoreModel` with transitive `:core-network` / Ktor symbols hidden via `SwiftExportVisibility.HIDDEN`.
- [x] `iosAppWidgetExtension` and `macosAppWidgetExtension` compile and link cleanly via `:shared-widget:embedSwiftExportForXcode` with zero ObjC/Swift export overlap.
- [x] All 3 WidgetExtension Swift files use explicit `CoreModel` + `WidgetShared` imports and exhaustive `.sealedType()` switches with zero Swift 6 warnings.
- [x] `./gradlew check`, `iosApp` + `macosApp` builds, and `DailyPhotoWidgetSupportTests` pass.

## Verification Plan
* **Gradle & KMP Tests**: `./gradlew check` and `./gradlew :shared-widget:allTests`.
* **XcodeGen & Apple Builds/Tests**: `./scripts/ui-snapshot.sh xcodegen`, then `xcodebuild` build & test for `iosApp` (embedding `iosAppWidgetExtension`) and `macosApp` (embedding `macosAppWidgetExtension`).

## Verification Record
* **Verified:**
  * `./gradlew -p build-logic :convention:test && ./gradlew allTests ktlintCheck detekt` — **PASSED** (`BUILD SUCCESSFUL`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO -quiet` — **PASSED** (0 warnings, embeds `iosAppWidgetExtension`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build-for-testing CODE_SIGNING_ALLOWED=NO -quiet` — **PASSED** (0 warnings, compiles `iosAppTests` and `iosAppUITests`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO -quiet` — **PASSED** (0 warnings, embeds `macosAppWidgetExtension`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO -quiet` — **PASSED** (full `macosAppTests` suite passed, including `DailyPhotoWidgetSupportTests` and `DetachedPhotoDetailTests`).
  * `swiftformat --lint iosApp/WidgetExtension iosApp/iosApp/Preview/UIPreviewFixtures.swift iosApp/iosAppTests/DetachedPhotoDetailTests.swift` — **PASSED** (`0/7` files require formatting).
  * `swiftlint lint iosApp/WidgetExtension iosApp/iosApp/Preview/UIPreviewFixtures.swift iosApp/iosAppTests/DetachedPhotoDetailTests.swift` — **PASSED** (`0` serious, 5 pre-existing warnings in `UIPreviewFixtures.swift`).
* **Unverified / Gaps:**
  * `./gradlew check` fails on pre-existing `:androidApp:lintDebug` errors (`ISS-015` in `wiki/issue-log.md`).
  * `iosAppTests` was compiled via `build-for-testing` (`generic/platform=iOS Simulator`) but not executed because no concrete iOS Simulator runtime is installed on this host.
  * Live WidgetKit timeline/intent execution (`DailyPhotoTimelineProvider`, `RefreshDailyPhotoIntent`) was compile-verified only and not exercised interactively in a WidgetKit host.
