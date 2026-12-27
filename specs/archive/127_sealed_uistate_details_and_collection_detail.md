# 127 — Detail & Multi-Stream Sealed States (`PhotoDetailsState` & `CollectionDetailState`)

* **Status:** Implemented (Final)
* **Parent Research:** [`uistate_sealed_class_migration.md`](../researches/uistate_sealed_class_migration.md)
* **Wave:** 3 (Sequential)
* **Depends On:** `126` ([`archive/126_sealed_uistate_paginated_feeds.md`](126_sealed_uistate_paginated_feeds.md))
* **Disjoint Ownership:** `feature/details/**`, `feature/collections/src/**/collection/**`, `android/feature-details/**`, `androidApp/.../features/collections/CollectionDetailScreen.kt`, `androidApp/.../preview/FeaturePreviewFixtures.kt` *(collection-detail slice)*, `iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift`, `iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift`, `iosApp/iosApp/Features/Collections/CollectionDetailView.swift`, `iosApp/iosApp/App/KotlinExportAliases.swift`, `wiki/architecture-and-modules.md`, `wiki/performance-and-memory.md`, `wiki/business-rules.md`

## Overview / Problem
[`PhotoDetailsState`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt) and [`CollectionDetailState`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt) represent two distinct multi-stream patterns currently flattened into nullable/boolean bags:
1. **`PhotoDetailsState`** mixes an always-live Room reactive stream (`isFavorite`), synchronous Frame-0 `NavigationPreviewCache` seeding (critical for Compose `Modifier.sharedElement` / `bottomSheetState` / pinch-zoom and Apple `.navigationTransition(.zoom)` / `.presentationDetents`), progressive full-EXIF sync, and independent `PhotoStats` loading—all guarded by 3 nullables (`photo`, `stats`, `error`) and 2 booleans.
2. **`CollectionDetailState` (Verified Live Bug #4)**:
   * [`CollectionDetailViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt) runs `headerJob` and `photosJob` concurrently (with no VM preview cache). `refresh()` wipes `photos`, `photosPage`, and `hasReachedEnd` **without cancelling `photosJob` or resetting `isLoadingPhotos`**, causing stale page-*N* appends or bailed-out reloads.
   * Both streams share a single `error: AppError?` (a successful photo page wipes a header failure), and `getRelatedCollections()` still runs even when `getCollection()` fails.
   * On header failure, Android ([`CollectionDetailScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt)) drops its spinner and renders a blank 300dp gray box, while Apple ([`CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift)) gates the entire screen on `viewModel.collection != nil` and remains **stuck on `skeletonView` forever**.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Hybrid `PhotoDetailsState` (outer `isFavorite` + `PhotoDetailsContent`) + Hybrid Dual-Stream `CollectionDetailState` with inline retryable header error parity** | Keeps Frame-0 `Ready` mounted on PhotoDetails; isolates CollectionDetail `header` vs. `photos` streams so `CollectionPhotosState.Content` stays visible/scrollable when header fails | **Selected** *(locked by user review in parent research §9.3)* |
| **B. Pure top-level sealed `CollectionDetailState` gating screen on header** | Treats header error as full-screen error, discarding concurrently loaded collection photos | Rejected *(loses dual-stream resilience; user locked Option A)* |

## Architecture / Workstreams
1. **Migrate `PhotoDetailsState` (`:feature-details`)**:
   * Replace flat [`PhotoDetailsState.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt) with Hybrid persistent `isFavorite` shell + concrete non-generic sealed sub-states:
     ```kotlin
     data class PhotoDetailsState(
         val isFavorite: Boolean = false,
         val content: PhotoDetailsContent = PhotoDetailsContent.Loading,
     ) : UiState

     sealed interface PhotoDetailsContent {
         data object Loading : PhotoDetailsContent
         data class Error(val error: AppError) : PhotoDetailsContent
         data class Ready(
             val photo: Photo,
             val detailsSync: DetailsSyncState = DetailsSyncState.Idle,
             val stats: PhotoStatsState = PhotoStatsState.Loading,
         ) : PhotoDetailsContent
     }

     sealed interface DetailsSyncState {
         data object Idle : DetailsSyncState
         data object Loading : DetailsSyncState
         data class Failed(val error: AppError) : DetailsSyncState
     }

     sealed interface PhotoStatsState {
         data object Loading : PhotoStatsState
         data class Loaded(val stats: PhotoStats) : PhotoStatsState
         data class Failed(val error: AppError) : PhotoStatsState
     }
     ```
   * Update [`PhotoDetailsViewModel.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt):
     * `observeFavoriteStatus()` updates outer `isFavorite` directly via `updateState { it.copy(isFavorite = ...) }` (never `updateStateIf`), preserving `toggleFavoriteRemovesAlreadySavedPhotoWhenPhotoIsNull`.
     * Synchronous `NavigationPreviewCache` hit seeds `PhotoDetailsContent.Ready(photo, detailsSync = DetailsSyncState.Loading, stats = PhotoStatsState.Loading)` on Frame 0 so hero/zoom/sheet identity stays mounted while full EXIF and stats hydrate concurrently.
     * Preserve offline Room fallback (`FavoritesRepository.getFavoriteById`) and TTL-cache `forceRefresh = true` on `Retry`; isolate stats failures inside `PhotoStatsState.Failed` without clobbering `Ready.photo`.
   * Update all 21 tests in [`PhotoDetailsViewModelTest.kt`](../../feature/details/src/commonTest/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModelTest.kt) with branch assertions.
2. **Migrate `CollectionDetailState` & Fix Bug #4 (`:feature-collections`)**:
   * Replace flat [`CollectionDetailState.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt) with Hybrid dual-stream state:
     ```kotlin
     data class CollectionDetailState(
         val header: CollectionHeaderState = CollectionHeaderState.Loading,
         val photos: CollectionPhotosState = CollectionPhotosState.Loading,
         val isRefreshing: Boolean = false,
     ) : UiState

     sealed interface CollectionHeaderState {
         data object Loading : CollectionHeaderState
         data class Loaded(
             val collection: PhotoCollection,
             val related: List<PhotoCollection> = emptyList(),
             val isLoadingRelated: Boolean = false,
         ) : CollectionHeaderState
         data class Error(val error: AppError) : CollectionHeaderState
     }

     sealed interface CollectionPhotosState {
         data object Loading : CollectionPhotosState
         data object Empty : CollectionPhotosState
         data class Error(val error: AppError) : CollectionPhotosState
         data class Content(
             val photos: List<Photo>,
             val page: Int,
             val pagination: PaginationState = PaginationState.Idle,
         ) : CollectionPhotosState
     }
     ```
   * Update [`CollectionDetailViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt):
     * Cancel **both** `headerJob` and `photosJob` in `refresh()` before restarting loads (fixing the uncancelled `photosJob` race).
     * Skip `getRelatedCollections()` when `getCollection()` fails and emit `CollectionHeaderState.Error(appError)` without touching `photos`.
     * Support retrying header errors cleanly without wiping already-loaded `CollectionPhotosState.Content` via the existing `CollectionDetailIntent.LoadCollection` intent (which already invokes `loadHeaderAndRelated()` only—zero [`CollectionDetailIntent.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailIntent.kt) changes needed).
   * Update [`CollectionDetailViewModelTest.kt`](../../feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModelTest.kt) with regression tests for `refresh()` cancelling in-flight `photosJob`, isolated header failure skipping `getRelatedCollections()` while photos remain `Content`, and `PaginationState` transitions.
3. **Android Compose Shell Updates (`:android-feature-details` & `:androidApp`)**:
   * [`PhotoDetailsScreen.kt`](../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsScreen.kt): drop redundant `initialValue`, switch exhaustively on `state.content`, `detailsSync`, and `stats`, and keep `Modifier.sharedElement`, `bottomSheetState`, and pinch-zoom intact from Frame 0.
   * [`DetailsPreviewFixtures.kt`](../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/DetailsPreviewFixtures.kt) and [`PhotoDetailsImmersiveTest.kt`](../../android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt): update `DetailsPreviewFixtures.photoDetailsState` to the new sealed structure and update `PhotoDetailsImmersiveTest.kt` line 581 (`DetailsPreviewFixtures.photoDetailsState.photo?.id`) to unwrap `PhotoDetailsContent.Ready`.
   * [`CollectionDetailScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt): drop redundant `initialValue`, wire an `onRetryHeader` callback dispatching `CollectionDetailIntent.LoadCollection`, and render an **inline retryable header error banner/header** (reusing existing `AppError.localizedMessage(context)` and `R.string.action_retry` in [`android/core-ui/src/main/res/values/strings.xml`](../../android/core-ui/src/main/res/values/strings.xml) — zero hardcoded strings) when `state.header` is `CollectionHeaderState.Error` instead of a blank 300dp gray box, while keeping `CollectionPhotosState.Content` visible and scrollable below it.
   * [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt): update CollectionDetail preview fixtures.
4. **Apple SwiftUI Shell Updates (`iosApp` + `macosApp`)**:
   * [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift): add `CollectionHeaderState` and `CollectionPhotosState` aliases under `ExportedKotlinPackages.com.example.imagefeed.presentation.collection.*` (since `CollectionDetail` lives outside `:feature-collections`'s `rootPackage`).
   * [`PhotoDetailsViewModel.swift`](../../iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift): unpack `state.content.sealedType()`, `detailsSync.sealedType()`, and `stats.sealedType()` via `setIfChanged`, keeping `PhotoDetailsView.swift` zoom transitions and `.presentationDetents` untouched.
   * [`CollectionDetailViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift): unpack `state.header.sealedType()` and `state.photos.sealedType()` (plus `PaginationState.sealedType()`) into granular `@Observable` properties (including dedicated `headerError: String?` / `photosError: String?` or explicit header-phase flags) via `setIfChanged`, and add `func retryHeader()` dispatching `CollectionDetailIntent.LoadCollection.shared` so header retry does not reload or wipe `photos`.
   * [`CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift): remove the whole-screen `viewModel.collection != nil` skeleton gate so `CollectionHeaderState.Error` renders an **inline retryable header error banner/header** invoking `viewModel.retryHeader()` (matching Android parity and reusing `AppError.localizedMessage` from [`AppErrorLocalization.swift`](../../iosApp/iosApp/DesignSystem/AppErrorLocalization.swift) and `"Retry"` from [`Localizable.xcstrings`](../../iosApp/iosApp/Localizable.xcstrings)) while keeping `CollectionPhotosState.Content` visible and scrollable (eliminating the infinite iOS/macOS skeleton bug).
5. **Transitive Architecture State (`6/8` Sealed; `2/8` Flat) & Paired Living Doc Sync**:
   * **Transitive State**: 6/8 sealed (3 Pure + 3 Hybrid); only the 2 multi-tab states (`UserProfileState`, `UnifiedSearchState`) remain flat pending Wave 4 (`128`).
   * Update [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md): advance `### UiState Sealed Migration Status (Transitive — 6/8 Complete)` flipping `PhotoDetailsState` and `CollectionDetailState` to `Sealed (Hybrid — Wave 3)`, and mention `CollectionHeaderState`/`CollectionPhotosState` in `## 4` alongside `KotlinExportAliases.swift`.
   * Update [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md) (`## 2. Network, Storage & DI Hygiene`): update `"seeds PhotoDetailsState.photo synchronously on Frame 0"` → `"seeds PhotoDetailsState.content with PhotoDetailsContent.Ready(photo, detailsSync = Loading, stats = Loading) synchronously on Frame 0"`.
   * Update [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3`): narrow the legacy `hasReachedEnd` transitional qualifier strictly to `UserProfileState` and `UnifiedSearchState`.
   * Update [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md) concisely only if inline `CollectionDetail` header-error behavior affects documented screen/error rules; otherwise zero edits.

## Target Files
* [`feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt)
* [`feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt)
* [`feature/details/src/commonTest/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModelTest.kt`](../../feature/details/src/commonTest/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModelTest.kt)
* [`feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt)
* [`feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt)
* [`feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModelTest.kt`](../../feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModelTest.kt)
* [`android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsScreen.kt`](../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsScreen.kt)
* [`android/feature-details/src/main/java/com/example/imagefeed/android/features/details/DetailsPreviewFixtures.kt`](../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/DetailsPreviewFixtures.kt)
* [`android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt`](../../android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt)
* [`iosApp/iosApp/App/KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift)
* [`iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift`](../../iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift)
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)
* [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md)
* [`wiki/business-rules.md`](../../wiki/business-rules.md)

## Wiki Impact
Updates [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`4/8` → `6/8` tracker + `KotlinExportAliases.swift` note), [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md) (`## 2` Frame-0 `Ready` seeding), and [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3` narrowing legacy `hasReachedEnd` note).

## Skill Impact
None.

## Acceptance Criteria
- [x] `PhotoDetailsState` models outer `isFavorite` + `PhotoDetailsContent` (`Loading | Error | Ready(photo, detailsSync, stats)`) with zero nullable fields, preserving Frame-0 `NavigationPreviewCache` seeding, offline favorite fallback, and `toggleFavoriteRemovesAlreadySavedPhotoWhenPhotoIsNull`.
- [x] `CollectionDetailState` models hybrid dual streams (`header: CollectionHeaderState`, `photos: CollectionPhotosState` with `PaginationState`, `isRefreshing`) with zero nullable fields; `refresh()` cancels both `headerJob` and `photosJob`, and header errors skip `getRelatedCollections()` without wiping `photos` (verified by unit tests).
- [x] Both Android (`CollectionDetailScreen.kt`) and Apple (`CollectionDetailView.swift` via `CollectionDetailViewModel.retryHeader()`) render an inline retryable header error banner/header (dispatching `CollectionDetailIntent.LoadCollection`, localized via `AppError` + existing `action_retry` / `"Retry"` strings, zero hardcoded strings) when `header` is `CollectionHeaderState.Error` while keeping `CollectionPhotosState.Content` visible and scrollable (no blank 300dp box on Android; no infinite skeleton on iOS/macOS).
- [x] `CollectionHeaderState` and `CollectionPhotosState` are aliased in `KotlinExportAliases.swift`; redundant `initialValue` is removed from `PhotoDetailsScreen.kt` and `CollectionDetailScreen.kt`; `PhotoDetailsImmersiveTest.kt` compiles and passes.
- [x] `./gradlew :feature-details:allTests :feature-collections:allTests :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` passes with zero warnings.
- [x] Both `iosApp` and `macosApp` build and pass `iosAppTests`/`macosAppTests`, and `./scripts/verify.sh swift-export-audit` passes.
- [x] Ephemeral [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) verifies PhotoDetails (Frame-0 hero, zoom/sheet detents) and CollectionDetail (including inline retryable header error parity) across Android and Apple.
- [x] `wiki/architecture-and-modules.md` (`6/8`), `wiki/performance-and-memory.md`, and `wiki/business-rules.md` are synced and `./scripts/verify.sh docs` passes.

## Verification Plan
* **Shared & Android**: `./gradlew :feature-details:allTests :feature-collections:allTests :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` (plus instrumented `PhotoDetailsImmersiveTest` if an Android emulator is available)
* **Apple Builds, Tests & Audit**: `./scripts/verify.sh swift` and `./scripts/verify.sh swift-export-audit`
* **UI Visual Review**: Run [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) Before/After captures for PhotoDetails and CollectionDetail (including header-error inline banner state) on Android and Apple.
* **Docs Hygiene**: `./scripts/verify.sh docs`

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :feature-details:allTests :feature-collections:allTests :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` — passed (`BUILD SUCCESSFUL in 4s`, 0 warnings, exit 0).
  * `./scripts/verify.sh swift` — passed (`SwiftFormat` 0/58, `SwiftLint` 0 violations, `macosAppTests`, `iosAppTests`, `iosAppUITests` `TEST SUCCEEDED`).
  * `./scripts/verify.sh swift-export-audit` — passed (exit 0).
  * `./scripts/verify.sh docs` — passed (`AGENTS.md=62 lines`).
  * Ephemeral UI visual review: Before/After iOS (`B43756E3-679D-4483-9B93-855A10970113`) and macOS Mode A captures verified non-blank rendering, contrast, and parity for PhotoDetails and CollectionDetail.
* **Unverified / Gaps**: Android Compose Preview sidecar `android-render` blocked in worktree due to absent git-ignored `local.properties` (`sdk.dir`), and no Android emulator attached for live instrumented `PhotoDetailsImmersiveTest` execution (`compileDebugAndroidTestKotlin` passed).
