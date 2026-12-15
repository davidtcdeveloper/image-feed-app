# 120 — Swift Export Surface Tightening & Build Hygiene

* **Status:** Implemented (Final)
* **Related Archived Research:** [`swift_export_migration_plan.md`](../researches/archive/swift_export_migration_plan.md) *(Follow-up to Specs [`111`](111_kotlin_2_5_toolchain_and_apple_deployment_targets.md)–[`114`](114_swift_async_sequence_and_interop_cleanup.md))*
* **Wave:** 3
* **Depends On:** `116`, `118`, `119`
* **Disjoint Ownership:** `core/model/src/commonMain/kotlin/com/example/imagefeed/model/{CollectionSummary,Topic}.kt`, `shared/build.gradle.kts`, `shared-widget/**`, `iosApp/WidgetExtension/**`, `iosApp/iosApp/App/AppDependencies.swift`, `iosApp/iosApp/App/KotlinExportAliases.swift` *(new)*, `ExportedKotlinPackages` typealias cleanup in Swift ViewModels/MCP/`UIVisualSnapshotTests.swift`, `iosApp/project.yml`, `scripts/xcode-embed-swift-export.sh` *(new)*, `androidApp/**/baseline-prof.txt`, `androidApp/**/startup-prof.txt`

## Overview / Problem
Inspection of generated Swift Export outputs (`shared-widget/build/SwiftExport/macosArm64/`) and build configurations post-Spec `114` identified several Swift API surface leaks, missing model properties, scattered alias workarounds, and build/profile hygiene issues:
1. **Missing `descriptionText` on `CollectionSummary` and `Topic`:** Verified in generated `CoreModel.swift`: Swift Export drops `val description: String?` on `CollectionSummary` and `Topic` due to `NSObject.description` inheritance, and neither model has the `descriptionText` bridge property added to `Photo` and `PhotoCollection`.
2. **Swift Export surface leaks:**
   * `OrgJetbrainsKotlinxKotlinxSerializationCore.swift` (4,484 lines) leaks into `WidgetShared` (and likely `Shared`) via `@Serializable` `Companion.serializer()` methods in `:core-model`.
   * `DailyPhotoCoordinator` is exported publicly in `WidgetShared.swift` even though Swift only uses `WidgetMetroHelper`, and `WidgetMetroHelper` sits under `di.WidgetMetroHelper.shared`.
   * `:shared`'s generated Swift Export headers on `HEAD` have not yet been audited after Specs `113`–`114`.
3. **Scattered `ExportedKotlinPackages.*` escapes (16 sites across 8 Swift files):** Leaf `rootPackage` settings in `shared/build.gradle.kts` force `ExportedKotlinPackages.com.example.imagefeed.*` escapes and scattered internal/global `typealias` declarations inside arbitrary feature ViewModels.
4. **Duplicated XcodeGen scripts & stale Android profiles:** `iosApp/project.yml` duplicates the same 25-line `JAVA_HOME` + `gradlew` pre-build script 4 times; 3 Android baseline/startup profile files still reference deleted `CommonFlow`; and `ISS-006` (Gradle Isolated Projects blocked on KSP `2.3.6`) has not been re-tested on KSP `2.3.15`.

## Options Evaluated
| Area | Option A | Option B | Verdict |
| :--- | :--- | :--- | :---: |
| **`ExportedKotlinPackages.*` Cleanup** | Widen `rootPackage` where collision-free and centralize remaining aliases in `App/KotlinExportAliases.swift` | Leave scattered `typealias` shims inside random feature ViewModels | **Option A** |
| **XcodeGen Pre-Build Scripts** | Extract shared `scripts/xcode-embed-swift-export.sh <task> <guard-var>` | Keep 4 identical 25-line inline scripts in `project.yml` | **Option A** |

## Architecture / Workstreams
1. **`descriptionText` Parity on `CollectionSummary` & `Topic` (`:core-model`)**:
   * Add `val descriptionText: String? get() = description` to `CollectionSummary.kt` and `Topic.kt` (matching `Photo` and `PhotoCollection`), and audit whether any Swift consumers of `CollectionSummary` or `Topic` should read `descriptionText`.
2. **Audit & Tighten `:shared` and `:shared-widget` Swift Export Surfaces**:
   * Run `:shared:embedSwiftExportForXcode` and `:shared-widget:embedSwiftExportForXcode` and inspect all generated `.swift` interface files on `HEAD`.
   * Hide `org.jetbrains.kotlinx:kotlinx-serialization-core` via `SwiftExportVisibility.HIDDEN` in `shared/build.gradle.kts` and `shared-widget/build.gradle.kts` if KGP `2.5.0` compiles cleanly with `@Serializable` models (if KGP rejects hiding companion serializers, document the exact compiler diagnostic for Spec `121`).
   * Mark `DailyPhotoCoordinator` and `WidgetScope` `internal` in `:shared-widget`, and flatten `WidgetMetroHelper` (`rootPackage` or package adjustment) so `WidgetExtension` calls `WidgetMetroHelper.shared` without the `di.` prefix.
3. **Centralize / Reduce `ExportedKotlinPackages.*` Escapes**:
   * Widen `rootPackage` prefixes in `shared/build.gradle.kts` where namespace collisions do not occur, and move any remaining required `ExportedKotlinPackages.*` aliases into `iosApp/iosApp/App/KotlinExportAliases.swift` (deleting scattered global/private shims from `PhotoDetailsViewModel.swift`, `UserProfileViewModel.swift`, `FeedViewModel.swift`, `CollectionDetailViewModel.swift`, `PosixStdioTransport.swift`, `McpHeadlessRunner.swift`, `AppDependencies.swift`, and `UIVisualSnapshotTests.swift`).
4. **Deduplicate `iosApp/project.yml` Pre-Build Scripts**:
   * Extract the 4 duplicated `JAVA_HOME` + `gradlew` pre-build scripts into an auto-approvable `scripts/xcode-embed-swift-export.sh` accepting `<gradle-task>` and `<guard-env-var>`, update `iosApp/project.yml`, and regenerate `iosApp.xcodeproj` via `./scripts/ui-snapshot.sh xcodegen`.
5. **Android Baseline Profile Cleanup & Empirical `ISS-006` Check**:
   * Remove stale `CommonFlow` lines from `androidApp/src/main/baseline-prof.txt`, `androidApp/src/release/generated/baselineProfiles/baseline-prof.txt`, and `androidApp/src/release/generated/baselineProfiles/startup-prof.txt`.
   * Execute `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true` on KSP `2.3.15` and record the exact result in the Verification Record for Spec `121` to update `wiki/issue-log.md`.

## Target Files
* [`core/model/src/commonMain/kotlin/com/example/imagefeed/model/CollectionSummary.kt`](../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/CollectionSummary.kt)
* [`core/model/src/commonMain/kotlin/com/example/imagefeed/model/Topic.kt`](../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/Topic.kt)
* [`shared/build.gradle.kts`](../../shared/build.gradle.kts)
* [`shared-widget/build.gradle.kts`](../../shared-widget/build.gradle.kts)
* `shared-widget/src/commonMain/kotlin/com/example/imagefeed/widget/**`
* `iosApp/WidgetExtension/**`
* `iosApp/iosApp/App/KotlinExportAliases.swift` *(new)*
* [`iosApp/iosApp/App/AppDependencies.swift`](../../iosApp/iosApp/App/AppDependencies.swift)
* [`iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift`](../../iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift)
* [`iosApp/iosApp/Features/Profile/UserProfileViewModel.swift`](../../iosApp/iosApp/Features/Profile/UserProfileViewModel.swift)
* [`iosApp/iosApp/Features/Feed/FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift)
* [`iosApp/iosApp/MCP/PosixStdioTransport.swift`](../../iosApp/iosApp/MCP/PosixStdioTransport.swift)
* [`iosApp/iosApp/MCP/McpHeadlessRunner.swift`](../../iosApp/iosApp/MCP/McpHeadlessRunner.swift)
* [`iosApp/iosAppTests/UIVisualSnapshotTests.swift`](../../iosApp/iosAppTests/UIVisualSnapshotTests.swift)
* [`iosApp/project.yml`](../../iosApp/project.yml)
* `scripts/xcode-embed-swift-export.sh` *(new)*
* [`androidApp/src/main/baseline-prof.txt`](../../androidApp/src/main/baseline-prof.txt)
* [`androidApp/src/release/generated/baselineProfiles/baseline-prof.txt`](../../androidApp/src/release/generated/baselineProfiles/baseline-prof.txt)
* [`androidApp/src/release/generated/baselineProfiles/startup-prof.txt`](../../androidApp/src/release/generated/baselineProfiles/startup-prof.txt)

## Wiki Impact
None *(deferred to Spec `121`)*.

## Skill Impact
None *(deferred to Spec `121`)*.

## Acceptance Criteria
- [x] `CollectionSummary` and `Topic` expose `descriptionText` in generated `CoreModel.swift`.
- [x] Generated `:shared` and `:shared-widget` Swift Export headers are inspected and tightened (`DailyPhotoCoordinator`/`WidgetScope` `internal`, `WidgetMetroHelper` flattened, and `kotlinx-serialization-core` hidden or empirically verified).
- [x] Scattered `ExportedKotlinPackages.*` aliases are consolidated/eliminated via `KotlinExportAliases.swift` and `rootPackage` tuning.
- [x] `iosApp/project.yml` invokes `scripts/xcode-embed-swift-export.sh` across all 4 targets with zero duplicated shell logic.
- [x] Stale `CommonFlow` entries are removed from all 3 Android baseline/startup profile files, and `ISS-006` (`-Dorg.gradle.unsafe.isolated-projects=true`) is empirically checked on KSP `2.3.15`.
- [x] Full cross-platform build, test, format, and lint checks pass (`./gradlew check`, `build-logic :convention:test`, `iosApp` + `macosApp` + WidgetExtensions, `swiftformat`, `swiftlint` including `iosApp/WidgetExtension`).

## Verification Record
- **Verified:**
  - `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true` — `BUILD SUCCESSFUL in 58s` (208 actionable tasks; confirms `ISS-006` passes on KSP `2.3.15`).
  - `./gradlew ktlintFormat && ./gradlew check && ./gradlew -p build-logic :convention:test` — `BUILD SUCCESSFUL` (788 tasks + 7 convention tasks).
  - `./scripts/ui-snapshot.sh xcodegen` — regenerated `iosApp.xcodeproj`.
  - `swiftformat --lint iosApp/iosApp iosApp/iosAppTests iosApp/WidgetExtension` — `0/57 files require formatting`.
  - `swiftlint lint iosApp/iosApp iosApp/iosAppTests iosApp/WidgetExtension` — `35 warnings, 0 serious` (0 in modified files or `WidgetExtension`).
  - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **`.
  - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1AD999B0-C062-4743-B69C-851B255C1FCC' test CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **`.
  - Inspected generated `CoreModel.swift` (`CollectionSummary.descriptionText`, `Topic.descriptionText`), `WidgetShared.swift` (`WidgetMetroHelper` at root, no `DailyPhotoCoordinator`/`WidgetScope`/`di`), and `OrgJetbrainsKotlinxKotlinxSerializationCore.swift` (reduced from 4,484 lines to 61 `KSerializer`-only lines via `SwiftExportVisibility.HIDDEN`).
- **Unverified / Gaps:**
  - None.

## Verification Plan
* **Gradle & Convention:** `./gradlew check`, `./gradlew -p build-logic :convention:test`, and `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true`
* **Apple Builds & Tests:** `./scripts/ui-snapshot.sh xcodegen`, `xcodebuild` build & test for `iosApp` and `macosApp` (including `iosAppWidgetExtension` and `macosAppWidgetExtension`).
* **Swift Format & Lint:** `swiftformat --lint iosApp/iosApp iosApp/iosAppTests iosApp/WidgetExtension` and `swiftlint lint iosApp/iosApp iosApp/iosAppTests iosApp/WidgetExtension`.
