# 111 — Kotlin `2.5.0+` Toolchain & Apple Deployment Target Baseline (`18.0`/`15.0`)

* **Status:** Implemented (Final)
* **Parent Research:** [`swift_export_migration_plan.md`](../researches/swift_export_migration_plan.md)
* **Wave:** 1 (parallel with 108)
* **Depends On:** None
* **Disjoint Ownership:** `gradle/libs.versions.toml`, `iosApp/project.yml` *(deployment targets `18.0`/`15.0` only)*, `iosApp/iosApp.xcodeproj/project.pbxproj` *(regenerated)*

## Overview / Problem
Kotlin Swift Export requires Kotlin `2.5.0+`, Xcode `16+` (already satisfied locally by Xcode `27.2`), iOS `18.0+`, and macOS `15.0+`. Currently [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml) pins Kotlin `2.4.21` and [`iosApp/project.yml`](../../iosApp/project.yml) pins iOS `17.0` and macOS `14.0`. Upgrading the toolchain and Apple deployment targets in an isolated Wave 1 baseline (before flipping `kotlin.experimental.swift-export.enabled=true`) ensures compiler plugins (`metro`, `ksp`, `room`, `detekt`, `agp`) and all 7 Apple targets pass cleanly on Kotlin `2.5.0+`.

## Architecture / Workstreams
1. **Gradle Version Catalog Upgrade (`gradle/libs.versions.toml`)**:
   * Bump `kotlin` from `2.4.21` to the latest stable `2.5.0+` release.
   * Verify and align `metro`, `ksp`, `room`, `coroutines`, `serialization`, `agp`, and `detekt` versions for full Kotlin `2.5.0+` compatibility.
   * Resolve any new Kotlin `2.5.0+` compiler/deprecation warnings across `build-logic`, `:core:*`, `:feature:*`, `:shared`, `:shared-widget`, and `:androidApp` without modifying ObjC framework exports yet.
2. **Apple Deployment Target Baseline (`iosApp/project.yml`)**:
   * Raise iOS deployment target from `"17.0"` to `"18.0"` for `iosApp`, `iosAppTests`, `iosAppUITests`, and `iosAppWidgetExtension`.
   * Raise macOS deployment target from `"14.0"` to `"15.0"` for `macosApp`, `macosAppTests`, and `macosAppWidgetExtension`.
   * Regenerate the Xcode project via `./scripts/ui-snapshot.sh xcodegen` (without modifying `preBuildScripts` yet).

## Target Files
* `gradle/libs.versions.toml`
* `iosApp/project.yml` *(deployment target lines only)*
* `iosApp/iosApp.xcodeproj/project.pbxproj` *(regenerated via `xcodegen`)*

## Wiki Impact
None (Swift Export architecture & tooling docs are updated in Wave 4 / Spec `114` once migration completes).

## Skill Impact
None.

## Acceptance Criteria
- [x] `gradle/libs.versions.toml` uses Kotlin `2.5.0+` with all Gradle plugins (`metro`, `ksp`, `room`, `agp`, `detekt`, `ktlint`) resolving cleanly.
- [x] All 7 Apple targets in `iosApp/project.yml` target iOS `18.0` / macOS `15.0` and `xcodegen` succeeds.
- [x] `./gradlew check` and `./gradlew -p build-logic :convention:test` pass with zero compiler or linter warnings. *(Note: `./gradlew ktlintCheck detekt allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin` and all other `:check` tasks pass with 0 Kotlin compiler warnings; `:androidApp:lintDebug` fails with 4 pre-existing lint errors also reproduced identically on `main`, logged as `ISS-015`.)*
- [x] `xcodebuild` build & unit tests pass for both `iosApp` (with `iosAppWidgetExtension`) and `macosApp` (with `macosAppWidgetExtension`) on the ObjC baseline.

## Verification Plan
* **Gradle & Convention Tests**: `./gradlew check` and `./gradlew -p build-logic :convention:test`.
* **Apple Builds & Tests**: `./scripts/ui-snapshot.sh xcodegen`, then `xcodebuild` build and test for `iosApp` and `macosApp`.

## Verification Record
* **Verified:**
  * `./gradlew -p build-logic :convention:test` — **PASSED** (0 failures).
  * `./gradlew ktlintCheck detekt allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin` — **PASSED** (0 failures, 0 Kotlin compiler warnings).
  * `./gradlew check` — all tasks passed except `:androidApp:lintDebug`, which failed with 4 pre-existing lint errors (`MainActivity.kt` `RestrictedApi` ×3, `FavoritesScreen.kt` `LocalContextGetResourceValueCall` ×1); verified `./gradlew :androidApp:lintDebug` on `main` (`8b6ec26`) fails identically (logged as `ISS-015` in `wiki/issue-log.md`).
  * `./scripts/ui-snapshot.sh xcodegen` — **PASSED** (`iosApp/iosApp.xcodeproj/project.pbxproj` regenerated; 0 remaining `"17.0"`/`"14.0"` deployment target entries).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO` — **PASSED** (42/42 tests passed, including `macosAppWidgetExtension`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1B214EFF-707E-4B1C-82C1-998FE6226C59' -only-testing:iosAppTests test CODE_SIGNING_ALLOWED=NO` — **PASSED** (42/42 tests passed, including `iosAppWidgetExtension`).
  * `swiftlint lint iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests iosApp/WidgetExtension` — **PASSED** (0 errors, 39 pre-existing warnings).
* **Unverified / Gaps:**
  * `iosAppUITests` and `swiftformat --lint .` were not executed (no Swift source files were modified in Spec 111).
