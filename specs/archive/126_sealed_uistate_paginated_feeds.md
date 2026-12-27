# 126 — Paginated Feed Sealed States (`CollectionsFeedState` & `FeedState`)

* **Status:** Implemented (Final)
* **Parent Research:** [`uistate_sealed_class_migration.md`](../researches/uistate_sealed_class_migration.md)
* **Wave:** 2 (Sequential)
* **Depends On:** `125` ([`125_sealed_uistate_canaries_favorites_random.md`](125_sealed_uistate_canaries_favorites_random.md))
* **Disjoint Ownership:** `feature/feed/src/**/feed/**`, `feature/collections/src/**/collections/**`, `androidApp/.../features/feed/FeedScreen.kt`, `androidApp/.../features/collections/CollectionsFeedScreen.kt`, `androidApp/.../preview/FeaturePreviewFixtures.kt` *(feed/collections slices)*, `iosApp/iosApp/Features/Feed/FeedViewModel.swift` *(`applyState` slice)*, `iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift`, `iosApp/iosApp/Features/Collections/CollectionsFeedView.swift`, `wiki/architecture-and-modules.md`, `wiki/business-rules.md`

## Overview / Problem
Both primary paginated feeds—[`CollectionsFeedState`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt) and [`FeedState`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt)—share flat boolean/nullable pagination flags (`isLoading`, `isRefreshing`, `hasReachedEnd`, `error: AppError?`) that harbor two verified live bugs and a Compose force-unwrap:
1. **Bug #1 (`FeedViewModel`)**:
   * `refresh()` cancels `pageJob` and sets `isRefreshing = true, error = null` without clearing `isLoading = false`; if refresh fails, `isLoading` remains permanently `true`, silently blocking `loadNextPage()`.
   * `selectTopic()` resets `isLoading = false` but forgets `isRefreshing = false`; switching topics mid-refresh leaves `isRefreshing = true`, causing the immediate `loadNextPage()` to bail out silently.
   * A single `error: AppError?` is shared across `loadTopics`, `refresh`, and `loadNextPage`, so a topic-load failure triggers full-screen `ErrorView` in [`FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt) and [`PhotosFeedView.swift`](../../iosApp/iosApp/Features/Feed/PhotosFeedView.swift) even while photos are healthy/loading.
2. **Bug #3 (`CollectionsFeedViewModel`)**:
   * `refresh()` cancels `pageJob` and sets `isRefreshing = true, error = null` without resetting `isLoading = false`; a failed refresh deadlocks `loadNextPage()`.
   * Tapping Retry in `ErrorView` invokes `Refresh` (which sets `isRefreshing = true, error = null` instead of `isLoading = true`), causing both loading and error branches to evaluate false and flashing an empty grid on Android and Apple.
   * [`CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt) uses `state.error!!`.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Pure Sealed `CollectionsFeedState` + Hybrid `FeedState` (shell `selectedTopicSlug` + `TopicsState` + `FeedContentState`) with in-`Content` `isRefreshing` & `PaginationState`** | Isolates topics vs. feed errors, keeps `LazyVerticalStaggeredGrid`/`ScrollView` and `FeedCategoryBar` `@Namespace` mounted during refresh/pagination | **Selected** *(locked in parent research §5.2–5.3)* |
| **B. Pure top-level sealed `FeedState` with separate `Refreshing` branch** | Destroys scroll position on pull-to-refresh and couples topic failures to photo grid | Rejected *(scroll & `@Namespace` regression)* |

## Architecture / Workstreams
1. **Migrate `CollectionsFeedState` & Fix Bug #3 (`:feature-collections`)**:
   * Replace flat [`CollectionsFeedState.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt) with Pure Top-Level Sealed + `:core-mvi` `PaginationState`:
     ```kotlin
     sealed interface CollectionsFeedState : UiState {
         data object Loading : CollectionsFeedState
         data object Empty : CollectionsFeedState
         data class Error(val error: AppError) : CollectionsFeedState
         data class Content(
             val collections: List<PhotoCollection>,
             val page: Int,
             val isRefreshing: Boolean = false,
             val pagination: PaginationState = PaginationState.Idle,
         ) : CollectionsFeedState
     }
     ```
   * Update [`CollectionsFeedViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModel.kt):
     * `Refresh` from `Error` or `Empty` cancels in-flight jobs and transitions to `Loading` (fixing the retry-from-error blank-grid flash).
     * `Refresh` from `Content` cancels `pageJob`, sets `isRefreshing = true`, resets `pagination` from `Loading` to `Idle` if needed, and keeps `Content` mounted (fixing refresh deadlock and preserving scroll position); failed refresh keeps items, clears `isRefreshing`, and emits a `UiEffect`.
     * `LoadNextPage` runs only when `state.value` is `Content` with `!isRefreshing && pagination == PaginationState.Idle`, setting `pagination = PaginationState.Loading`, advancing to `Idle` or `EndReached` on success, and resetting to `Idle` + emitting `UiEffect` on failure.
   * Update [`CollectionsFeedViewModelTest.kt`](../../feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModelTest.kt) with branch assertions plus regression tests for failed-refresh pagination recovery and retry-from-error transitioning to `Loading`.
2. **Migrate `FeedState` & Fix Bug #1 (`:feature-feed`)**:
   * Replace flat [`FeedState.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt) with Hybrid shell + two concrete non-generic sealed sub-states:
     ```kotlin
     data class FeedState(
         val selectedTopicSlug: String = "editorial",
         val topics: TopicsState = TopicsState.Loading,
         val feed: FeedContentState = FeedContentState.Loading,
     ) : UiState

     sealed interface TopicsState {
         data object Loading : TopicsState
         data class Loaded(val topics: List<Topic>) : TopicsState
         data class Error(val error: AppError) : TopicsState
     }

     sealed interface FeedContentState {
         data object Loading : FeedContentState
         data object Empty : FeedContentState
         data class Error(val error: AppError) : FeedContentState
         data class Content(
             val photos: List<Photo>,
             val page: Int,
             val isRefreshing: Boolean = false,
             val pagination: PaginationState = PaginationState.Idle,
         ) : FeedContentState
     }
     ```
   * Update [`FeedViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedViewModel.kt):
     * Isolate `loadTopics()` failures inside `TopicsState.Error` so they never clobber `feed` or trigger full-screen photo `ErrorView`.
     * Cancel both `refreshJob` and `pageJob` on `SelectTopic` and transition `feed = FeedContentState.Loading` (fixing mid-refresh topic-switch deadlock).
     * Follow the exact `CollectionsFeedViewModel` refresh/pagination state machine on `feed: FeedContentState`.
   * Update [`FeedViewModelTest.kt`](../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/feed/FeedViewModelTest.kt) with branch assertions plus regression tests for mid-refresh topic switch, failed refresh followed by `LoadNextPage`, and isolated `TopicsState.Error` alongside healthy `FeedContentState.Content`.
3. **Android Compose Shell Updates (`:androidApp`)**:
   * [`FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt): drop redundant `initialValue`, switch exhaustively on `state.topics` and `state.feed`, hoist narrow `(state.topics, state.selectedTopicSlug)` slice into the topic bar so pagination skips chrome recomposition, and preserve `LazyVerticalStaggeredGrid` / `SatinPullToRefreshBox` / `rememberSaveable selectedPhotoId`.
   * [`CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt): drop redundant `initialValue`, remove `state.error!!`, and switch exhaustively on `CollectionsFeedState`.
   * [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt): update Feed and CollectionsFeed preview fixtures.
4. **Apple SwiftUI Shell Updates (`iosApp` + `macosApp`)**:
   * [`FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift): unpack `state.topics.sealedType()` and `state.feed.sealedType()` inside `applyState` via `setIfChanged`, keeping [`PhotosFeedView.swift`](../../iosApp/iosApp/Features/Feed/PhotosFeedView.swift) (`ScrollView`, `.refreshable`, `FeedCategoryBar` `@Namespace categoryNamespace`) untouched and resilient to `TopicsState.Error`.
   * [`CollectionsFeedViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift): unpack `state.sealedType()` and `PaginationState.sealedType()` via `setIfChanged`. Note that [`CollectionsFeedView.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedView.swift) reads `viewModel.isLoading` for **both** initial skeleton (`collections.isEmpty && isLoading`) and bottom pagination spinner (`if viewModel.isLoading`), so set `isLoading = true` for `CollectionsFeedState.Loading` and `Content(..., pagination = PaginationState.Loading)` (keeping `isRefreshing` separate).
   * [`CollectionsFeedView.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedView.swift): verify Retry from `ErrorView` displays the loading skeleton (via `Error → Loading` emitting `collections = [], isLoading = true, error = nil`) without flashing an empty grid, handle `Empty` cleanly if needed, and preserve `.refreshable` and scroll position.
5. **Transitive Architecture State (`4/8` Sealed; `4/8` Flat) & Paired Living Doc Sync**:
   * **Transitive State**: 4/8 sealed (3 Pure: `FavoritesState`, `RandomPhotoState`, `CollectionsFeedState`; 1 Hybrid: `FeedState`); 4/8 flat pending Waves 3–4 (`127`–`128`).
   * Update [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md): advance `### UiState Sealed Migration Status (Transitive — 4/8 Complete)` flipping `CollectionsFeedState` (`Sealed — Pure + PaginationState`) and `FeedState` (`Sealed — Hybrid`); add 1-line guidance citing `FeedState` as the Hybrid exemplar and noting `isRefreshing` + `pagination` stay inside `Content`.
   * Update [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3. Feed, Topic Curation & Pagination Rules`): replace stale `hasReachedEnd = true` / `isLoading || isRefreshing || hasReachedEnd` wording for `FeedState` & `CollectionsFeedState` with `PaginationState.EndReached` / `Content.isRefreshing`, explicitly noting `CollectionDetailState`, `UserProfileState`, and `UnifiedSearchState` still use legacy `hasReachedEnd` until Waves 3–4.
   * Verify [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md)'s existing 1-line `FeedViewModelTest.kt` exemplar link remains accurate (no boilerplate added).

## Target Files
* [`feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt)
* [`feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModel.kt)
* [`feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModelTest.kt`](../../feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModelTest.kt)
* [`feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt)
* [`feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedViewModel.kt)
* [`feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/feed/FeedViewModelTest.kt`](../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/feed/FeedViewModelTest.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt)
* [`iosApp/iosApp/Features/Feed/FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionsFeedView.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedView.swift)
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)
* [`wiki/business-rules.md`](../../wiki/business-rules.md)

## Wiki Impact
Updates [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`2/8` → `4/8` tracker + Hybrid exemplar note) and [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3` `PaginationState` wording for feeds with transitional note for remaining screens).

## Skill Impact
None (verify existing `FeedViewModelTest.kt` link in [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md) remains valid).

## Acceptance Criteria
- [x] `CollectionsFeedState` is a pure `sealed interface` using `PaginationState` and `FeedState` is a hybrid shell (`selectedTopicSlug` + `TopicsState` + `FeedContentState` using `PaginationState`) with zero nullable fields.
- [x] Bugs #1 and #3 are fixed and covered by `commonTest` regressions: mid-refresh topic switch does not deadlock, failed refresh does not block `LoadNextPage`, `TopicsState.Error` does not trigger full-screen photo `ErrorView`, and `Refresh` from `Error`/`Empty` transitions to `Loading` without an empty-grid flash.
- [x] `CollectionsFeedScreen.kt` has zero `!!` casts, and both `FeedScreen.kt` and `CollectionsFeedScreen.kt` drop redundant `initialValue` parameters while preserving scroll position and pull-to-refresh continuity.
- [x] Both `iosApp` and `macosApp` build and pass `iosAppTests`/`macosAppTests` with granular `@Observable` unpacking via `.sealedType()` + `setIfChanged`.
- [x] `./gradlew :feature-feed:allTests :feature-collections:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` passes with zero warnings.
- [x] Ephemeral [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) confirms Feed and CollectionsFeed rendering parity (including retry-from-error and pull-to-refresh states).
- [x] `wiki/architecture-and-modules.md` (`4/8`) and `wiki/business-rules.md` (`## 3`) are synced and `./scripts/verify.sh docs` passes.

## Verification Plan
* **Shared & Android**: `./gradlew :feature-feed:allTests :feature-collections:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain`
* **Apple Builds, Tests & Audit**: `./scripts/verify.sh swift` and `./scripts/verify.sh swift-export-audit`
* **UI Visual Review**: Run [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) Before/After captures for Feed and CollectionsFeed across Android and Apple.
* **Docs Hygiene**: `./scripts/verify.sh docs`

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :feature-feed:allTests :feature-collections:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` — passed (`BUILD SUCCESSFUL in 9s`, 482 tasks, exit code 0).
  * `./scripts/verify.sh swift` — passed (`SwiftFormat` 0/58, `SwiftLint` 0 violations in 58 files, `macosAppTests`, `iosAppTests`, `iosAppUITests` `** TEST SUCCEEDED **`).
  * `./scripts/verify.sh swift-export-audit` — passed (exit code 0).
  * `./scripts/verify.sh docs` — passed (`AGENTS.md=62 lines`).
  * Ephemeral UI visual review: Before/After iOS (22 PNGs) and macOS (13 PNGs) Mode A captures verified non-blank rendering and parity for Feed and CollectionsFeed.
* **Unverified / Gaps**: Android Compose Preview sidecar `android-render` blocked in worktree due to absent git-ignored `local.properties` (`sdk.dir`); Android Compose previews verified compiling cleanly via `:androidApp:assembleDebug`.
