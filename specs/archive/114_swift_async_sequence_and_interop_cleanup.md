# 114 — Native `AsyncSequence` ViewModel Migration & ObjC Interop Cleanup

* **Status:** Implemented (Final)
* **Parent Research:** [`swift_export_migration_plan.md`](../researches/archive/swift_export_migration_plan.md)
* **Wave:** 4
* **Depends On:** `113`
* **Disjoint Ownership:** `iosApp/iosApp/Features/*/*ViewModel.swift`, `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/CommonFlow.kt`, `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt`, `@HiddenFromObjC` cleanup in `shared/src/commonMain/kotlin/com/example/imagefeed/di/**` & `feature/*/di/**` & `core/database/**/DatabaseModule.kt` & `shared-widget/**/WidgetMetro.kt`, `wiki/architecture-and-modules.md`, `.agents/skills/verification-and-linting/SKILL.md`

## Overview / Problem
Once `:shared` compiles cleanly with Swift Export (Spec `113`), the legacy ObjC-era `CommonFlow<T>` / `Closeable` / `iosState.watch` / `iosEffects.watch` wrappers and `@kotlin.native.HiddenFromObjC` annotations are obsolete. Migrating the 7 Swift ViewModel wrappers to Kotlin Swift Export's native `asAsyncSequence()` with `@MainActor` `Task` lifecycle management lets us retire `CommonFlow.kt`, `iosState`, `iosEffects`, and `@HiddenFromObjC` boilerplate while updating living documentation and verification skills.

## Options Evaluated
| Option | Approach | Verdict | Rationale |
| :--- | :--- | :---: | :--- |
| **A. Two-Step (`113` cutover -> `114` `AsyncSequence` & cleanup)** | Migrate `iosState.watch` -> `asAsyncSequence()` and retire `CommonFlow.kt` after `113` | **Selected** | Isolates Swift concurrency (`Task` / `@MainActor` / `deinit` cancellation) behavior changes from Swift Export compilation changes. |
| **B. Keep `CommonFlow` indefinitely** | Leave `iosState.watch` / `Closeable` in `:core-mvi` | Rejected | Retains dead ObjC-era bridging code and `MainActor.assumeIsolated` boilerplate. |

## Architecture / Workstreams
1. **Migrate 7 Swift ViewModel Wrappers to `AsyncSequence` (`iosApp/iosApp/Features/*/*ViewModel.swift`)**:
   * Update `FeedViewModel`, `CollectionsFeedViewModel`, `CollectionDetailViewModel`, `FavoritesViewModel`, `SearchViewModel`, `UserProfileViewModel`, and `PhotoDetailsViewModel`:
     * Replace `iosState.watch` / `iosEffects.watch` + `Closeable` with `@MainActor` `Task` loops iterating `viewModel.state.asAsyncSequence()` and `viewModel.effects.asAsyncSequence()`.
     * Check `Task.isCancelled` cleanly and cancel observation tasks alongside calling `viewModel.clear()` in `deinit` with zero Swift 6 `Sendable` / actor-isolation warnings.
     * *(Note: If Spec `113` already had to convert these 7 ViewModels due to `CommonFlow<T>` generic erasure, verify/audit `deinit` cancellation and `@MainActor` isolation here.)*
2. **Retire `CommonFlow.kt` & `@HiddenFromObjC` Boilerplate (`:core-mvi`, DI modules)**:
   * Remove `CommonFlow.kt`, `Closeable`, `iosState`, and `iosEffects` from `MviViewModel.kt` (and any unused `commonMain`/`appleMain` helpers).
   * Audit and remove the 10 `@kotlin.native.HiddenFromObjC` / `@OptIn(ExperimentalObjCRefinement::class)` annotations across DI modules (`DatabaseModule`, `PhotoDetailsModule`, `SearchModule`, `ProfileModule`, `FeedModule`, `CollectionsModule`, `AppModule`, `WidgetModule`, `AppScope`, `WidgetScope`) where superseded by `SwiftExportVisibility.HIDDEN` / `internal` visibility.
3. **Wiki & Skill Sync (`wiki/architecture-and-modules.md`, `.agents/skills/verification-and-linting/SKILL.md`)**:
   * Update `wiki/architecture-and-modules.md` (Sections 1, 3, and 4) to document Kotlin Swift Export (`embedSwiftExportForXcode`), explicit per-module Swift imports, `.sealedType()`, and `AsyncSequence` ViewModel observation.
   * Update `.agents/skills/verification-and-linting/SKILL.md` to replace any stale `embedAndSignAppleFrameworkForXcode`, `CommonFlow`, or `description_` references.

## Target Files
* `iosApp/iosApp/Features/Feed/FeedViewModel.swift`
* `iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift`
* `iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift`
* `iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift`
* `iosApp/iosApp/Features/Search/SearchViewModel.swift`
* `iosApp/iosApp/Features/Profile/UserProfileViewModel.swift`
* `iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift`
* `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/CommonFlow.kt` *(deleted)*
* `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt`
* DI modules & scopes (`DatabaseModule.kt`, `PhotoDetailsModule.kt`, `SearchModule.kt`, `ProfileModule.kt`, `FeedModule.kt`, `CollectionsModule.kt`, `Metro.kt`, `WidgetMetro.kt`)
* `wiki/architecture-and-modules.md`
* `.agents/skills/verification-and-linting/SKILL.md`

## Wiki Impact
[Architecture & Modules](../../wiki/architecture-and-modules.md) (Sections 1, 3, 4: document Swift Export, per-module Swift imports, `.sealedType()`, and `AsyncSequence` MVI observation).

## Skill Impact
[Verification & Linting](../../.agents/skills/verification-and-linting/SKILL.md) (replace stale `embedAndSignAppleFrameworkForXcode` / `CommonFlow` / `description_` references), plus [iOS Glass Design](../../.agents/skills/ios-glass-design/SKILL.md) and [KMP Architecture](../../.agents/skills/kmp-architecture/SKILL.md).

## Acceptance Criteria
- [x] All 7 Swift ViewModels observe `state` and `effects` via `@MainActor` `Task` + `asAsyncSequence()` and cancel tasks + call `viewModel.clear()` in `deinit`.
- [x] `CommonFlow.kt`, `Closeable`, `iosState`, `iosEffects`, and obsolete `@HiddenFromObjC` annotations are removed with zero dead code or compiler/Swift 6 warnings.
- [x] `wiki/architecture-and-modules.md` and `.agents/skills/verification-and-linting/SKILL.md` reflect Swift Export accurately.
- [x] Full cross-platform verification passes (`./gradlew check`, `./gradlew -p build-logic :convention:test`, `iosApp` + `macosApp` builds & tests, and ephemeral UI visual snapshots).

## Verification Record
* **Verified:**
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew check` → `BUILD SUCCESSFUL`
  * `./gradlew -p build-logic :convention:test --rerun-tasks` → `BUILD SUCCESSFUL` (`7 actionable tasks: 7 executed`)
  * `swiftformat --lint iosApp/iosApp iosApp/iosAppTests` → `0/51 files require formatting.`
  * `swiftlint lint iosApp/iosApp/Features/*/*ViewModel.swift iosApp/iosAppTests/PlatformNavigationShellTests.swift` → `0 violations, 0 serious in 8 files.`
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO -quiet` → exit code `0` (includes `testFavoritesViewModelEffectsAsyncSequenceAndDeinitCancellation`)
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1B214EFF-707E-4B1C-82C1-998FE6226C59' test -only-testing:iosAppTests CODE_SIGNING_ALLOWED=NO -quiet` → exit code `0` (includes `testFavoritesViewModelEffectsAsyncSequenceAndDeinitCancellation`)
  * `./scripts/ui-snapshot.sh macos-mode-a` → `** TEST SUCCEEDED **` (`macosAppTests/UIVisualSnapshotTests`: 2 tests, 0 failures)
  * `./scripts/ui-snapshot.sh ios-mode-a ... 1B214EFF-707E-4B1C-82C1-998FE6226C59` → `** TEST SUCCEEDED **` (`iosAppTests/UIVisualSnapshotTests`: 2 tests, 0 failures)
* **Unverified / Gaps:**
  * `FeedViewModel.fetchRandomPhotoId(completion:)` was not exercised at runtime against a live/mocked `RandomPhotoViewModel`.
  * `iosAppUITests` (`ios-mode-b`) was not re-run in the final pass.
  * The 5 `public object` Metro `@BindingContainer`s in `:feature-*` retain `@HiddenFromObjC` as required by Kotlin 2.5.0 Swift Export to prevent Metro `Companion` `init()` collisions.
