# 125 — Pure-Sealed UiState Canaries (`FavoritesState` & `RandomPhotoState`)

* **Status:** Implemented (Final)
* **Parent Research:** [`uistate_sealed_class_migration.md`](../researches/uistate_sealed_class_migration.md)
* **Wave:** 1 (Sequential)
* **Depends On:** `124` ([`124_mvi_sealed_state_foundation.md`](124_mvi_sealed_state_foundation.md))
* **Disjoint Ownership:** `feature/favorites/**`, `feature/feed/src/**/random/**`, `androidApp/.../features/favorites/FavoritesScreen.kt`, `androidApp/.../MainActivity.kt` *(random-photo slices)*, `androidApp/.../preview/FeaturePreviewFixtures.kt` *(favorites slice)*, `iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift`, `iosApp/iosApp/Features/Feed/FeedViewModel.swift` *(random-photo observation slice)*, `iosApp/iosApp/App/KotlinExportAliases.swift` *(random alias check)*, `iosApp/iosAppTests/PlatformNavigationShellTests.swift` *(random tests)*, `wiki/architecture-and-modules.md`

## Overview / Problem
The two single-stream screens without persistent chrome—[`FavoritesState`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt) and [`RandomPhotoState`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt)—are the lowest-risk end-to-end canaries to prove pure top-level `sealed interface` states across KMP, Kotlin 2.5.0 Swift Export `.sealedType()`, `KotlinExportAliases.swift`, Android Compose (without redundant `initialValue`), Apple `@Observable` `setIfChanged` wrappers, and Swift unit tests.

Additionally, [`RandomPhotoViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModel.kt) currently has a verified live bug (**Bug #2**):
* When `photos.firstOrNull()` is `null`, it emits an intermediate `Idle`-looking state (`photo = null, isLoading = false, error = null`) before emitting `error = AppError.NotFound` on the next line (torn 2-step empty emission).
* Retry and failure paths never clear a previously loaded `photo`, allowing simultaneous `photo != null && error != null`, which causes [`FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift) (checking `state.photo` before `state.error`) to misfire on ViewModel reuse.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. `FavoritesState` with 3 branches (`Loading \| Empty \| Content`) + snackbar `UiEffect`** | Preserve existing Room read-error snackbar `UiEffect` over `Empty` without adding an inline `Error` branch | **Selected** *(locked by user review in parent research §9.1)* |
| **B. `FavoritesState` with 4 branches (adding inline `Error(AppError)`)** | Replace snackbar error handling with a full-screen inline error branch | Rejected *(user confirmed 3-branch default)* |

## Architecture / Workstreams
1. **Migrate `FavoritesState` (`:feature-favorites`)**:
   * Replace flat `data class FavoritesState` in [`FavoritesState.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt) with a 3-branch pure top-level sealed hierarchy:
     ```kotlin
     sealed interface FavoritesState : UiState {
         data object Loading : FavoritesState
         data object Empty : FavoritesState
         data class Content(val photos: List<Photo>) : FavoritesState
     }
     ```
   * Update [`FavoritesViewModel.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModel.kt) to initialize with `FavoritesState.Loading`, emit `Empty` when favorites list is empty and `Content(photos)` when non-empty, and keep Room read failures emitting the existing snackbar `UiEffect` while settling into `Empty`.
   * Update [`FavoritesViewModelTest.kt`](../../feature/favorites/src/commonTest/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModelTest.kt) with exhaustive branch assertions (`assertIs<...>`) covering `Loading`, `Empty`, `Content`, and Room error `UiEffect`.
2. **Migrate `RandomPhotoState` & Fix Bug #2 (`:feature-feed`)**:
   * Replace flat `data class RandomPhotoState` in [`RandomPhotoState.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt) with:
     ```kotlin
     sealed interface RandomPhotoState : UiState {
         data object Idle : RandomPhotoState
         data object Loading : RandomPhotoState
         data class Loaded(val photo: Photo) : RandomPhotoState
         data class Error(val error: AppError) : RandomPhotoState
     }
     ```
   * Update [`RandomPhotoViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModel.kt) to initialize with `Idle`, transition atomically to `Loading` (ignoring re-entrant fetches while already `Loading`), collapse the torn empty-result emission into a single atomic `if (photo != null) Loaded(photo) else Error(AppError.NotFound)`, and replace stale `photo` on retry/error cleanly.
   * Update [`RandomPhotoViewModelTest.kt`](../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModelTest.kt) with branch assertions and regression coverage verifying no torn intermediate `Idle` emission on empty response and no stale `photo` retained on subsequent failure.
3. **Android Compose Shell Updates (`:androidApp`)**:
   * [`FavoritesScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/favorites/FavoritesScreen.kt): drop redundant `initialValue = FavoritesState()` from `collectAsStateWithLifecycle()`, switch exhaustively via `when (state)` on `Loading`, `Empty`, `Content`, and update the two inline `@Preview` composables (lines 302 & 315: `FavoritesState(isLoading = false)` → `FavoritesState.Empty`).
   * [`MainActivity.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt): line 296 already omits `initialValue` on `randomPhotoViewModel.state.collectAsStateWithLifecycle()`; update all three `RandomPhotoState` reads:
     * Line 374 (`ExpressiveNavigationRail`): `isRandomLoading = randomPhotoState is RandomPhotoState.Loading`.
     * Line 442 (`RandomPhotoDiscoveryEffects` shake guard): `if (randomPhotoViewModel.state.value !is RandomPhotoState.Loading)`.
     * Line 456 (`RandomPhotoEffect.PhotoFetched` preview seeding): `(randomPhotoViewModel.state.value as? RandomPhotoState.Loaded)?.photo?.takeIf { it.id == effect.photoId }`.
   * [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt): update Favorites preview fixtures to `FavoritesState.Content(...)` / `FavoritesState.Empty`.
4. **Apple SwiftUI Shell Updates (`iosApp` + `macosApp`)**:
   * [`FavoritesViewModel.swift`](../../iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift): unpack `state.sealedType()` exhaustively inside `applyState` (`.loading`, `.empty`, `.content(let s)`) into existing granular `@Observable` properties via `setIfChanged`. Zero SwiftUI view edits needed.
   * [`FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift): unpack `RandomPhotoState.sealedType()` exhaustively in `observeRandomPhotoState` (`.idle`, `.loading`, `.loaded(let s)`, `.error(let e)`), eliminating the stale-photo-before-error ordering hazard.
   * [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift): verify existing `RandomPhotoState` alias resolves cleanly against the sealed interface.
   * [`PlatformNavigationShellTests.swift`](../../iosApp/iosAppTests/PlatformNavigationShellTests.swift): update `RandomPhotoState` assertions/checks to exhaustive `.sealedType()` matching.
   * Keep [`MviObservation.swift`](../../iosApp/iosApp/Features/Common/MviObservation.swift) untouched.
5. **Transitive Architecture State (`2/8` Sealed; `6/8` Flat) & Paired Living Doc Sync**:
   * **Transitive State**: 2/8 sealed (`FavoritesState`, `RandomPhotoState` — both Pure); 6/8 flat pending Waves 2–4 (`126`–`128`).
   * Update [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md): advance `### UiState Sealed Migration Status (Transitive — 2/8 Complete)` flipping `FavoritesState` and `RandomPhotoState` to `Sealed (Pure — Wave 1)` with canonical links; keep the remaining 6 rows `Flat (Pending Wave 2–4)`.
   * No skill edits unless Wave 1 uncovers an empirical Swift Export or test-harness gotcha.

## Target Files
* [`feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt)
* [`feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModel.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModel.kt)
* [`feature/favorites/src/commonTest/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModelTest.kt`](../../feature/favorites/src/commonTest/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModelTest.kt)
* [`feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt)
* [`feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModel.kt)
* [`feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModelTest.kt`](../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModelTest.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/favorites/FavoritesScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/favorites/FavoritesScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt)
* [`iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift`](../../iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift)
* [`iosApp/iosApp/Features/Feed/FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift)
* [`iosApp/iosApp/App/KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift)
* [`iosApp/iosAppTests/PlatformNavigationShellTests.swift`](../../iosApp/iosAppTests/PlatformNavigationShellTests.swift)
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)

## Wiki Impact
Updates [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) transitive migration table (`0/8` → `2/8`, marking `FavoritesState` and `RandomPhotoState` as `Sealed (Pure — Wave 1)`).

## Skill Impact
None (unless an empirical Swift Export or test-harness gotcha is discovered during implementation).

## Acceptance Criteria
- [x] `FavoritesState` is a 3-branch pure `sealed interface` (`Loading | Empty | Content(photos)`) with zero nullable fields, preserving Room read-error snackbar `UiEffect` behavior.
- [x] `RandomPhotoState` is a 4-branch pure `sealed interface` (`Idle | Loading | Loaded(photo) | Error(error)`) with zero nullable fields; `RandomPhotoViewModel` emits no torn intermediate `Idle` state on empty responses and never retains a stale `photo` alongside an `Error` (verified by unit tests).
- [x] `FavoritesScreen.kt` drops its redundant `initialValue` parameter on `collectAsStateWithLifecycle()`, updates its inline `@Preview` states, and handles sealed branches exhaustively; `MainActivity.kt` updates `isRandomLoading` (L374), shake-guard (L442), and `PhotoFetched` preview seeding (L456) to pattern-match `RandomPhotoState`.
- [x] `FavoritesViewModel.swift` and `FeedViewModel.swift` unpack `.sealedType()` exhaustively via `setIfChanged` with zero edits to `MviObservation.swift`, and `PlatformNavigationShellTests.swift` passes on both `iosApp` and `macosApp`.
- [x] `./gradlew :feature-favorites:allTests :feature-feed:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` passes with zero warnings.
- [x] Both `iosApp` and `macosApp` build and pass `iosAppTests`/`macosAppTests`, `./scripts/verify.sh swift-export-audit` passes, and `wiki/architecture-and-modules.md` is updated to `2/8` with `./scripts/verify.sh docs` passing.

## Verification Plan
* **Shared & Android**: `./gradlew :feature-favorites:allTests :feature-feed:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain`
* **Apple Builds, Tests & Audit**: `./scripts/verify.sh swift` and `./scripts/verify.sh swift-export-audit`
* **Docs Hygiene**: `./scripts/verify.sh docs`

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :feature-favorites:allTests :feature-feed:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` — passed (`BUILD SUCCESSFUL in 7s`, exit code 0, 484 tasks).
  * `./scripts/verify.sh swift` — passed (exit code 0; `SwiftFormat` 0/58, `SwiftLint` 0 violations/58, `macosAppTests`, `iosAppTests`, `iosAppUITests` `** TEST SUCCEEDED **`).
  * `./scripts/verify.sh swift-export-audit` — passed (exit code 0).
  * `./scripts/verify.sh docs` — passed (`AGENTS.md=62 lines`).
* **Unverified / Gaps**: None.
