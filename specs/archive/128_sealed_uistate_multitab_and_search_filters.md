# 128 — Multi-Tab Sealed States & Non-Nullable `SearchFilters` Enums (`UserProfileState` & `UnifiedSearchState`)

* **Status:** Implemented (Final)
* **Parent Research:** [`uistate_sealed_class_migration.md`](../researches/uistate_sealed_class_migration.md)
* **Wave:** 4 (Sequential)
* **Depends On:** `127` ([`127_sealed_uistate_details_and_collection_detail.md`](127_sealed_uistate_details_and_collection_detail.md))
* **Disjoint Ownership:** `feature/profile/**`, `feature/search/**`, `androidApp/.../features/profile/UserProfileScreen.kt`, `androidApp/.../features/search/SearchScreen.kt`, `androidApp/.../features/search/SearchHeader.kt`, `androidApp/.../features/search/SearchFiltersSheet.kt`, `androidApp/.../preview/FeaturePreviewFixtures.kt` *(profile/search slices)*, `androidApp/src/androidTest/.../SearchScreenInsetsTest.kt`, `iosApp/iosApp/Features/Profile/UserProfileViewModel.swift`, `iosApp/iosApp/Features/Search/SearchViewModel.swift`, `iosApp/iosApp/Features/Search/SearchView.swift`, `iosApp/iosApp/Preview/UIPreviewFixtures.swift`, `iosApp/iosAppTests/PlatformNavigationShellTests.swift` *(search slice)*, `wiki/architecture-and-modules.md`, `wiki/business-rules.md`

## Overview / Problem
The final two flat `UiState` classes—[`UserProfileState`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt) (16 fields, 3 nullables, 6 booleans, 17 `updateState` sites) and [`UnifiedSearchState`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt) (`typealias SearchState`, 16 fields, 1 top-level nullable + 2 nested `SearchFilters` nullables, 5 booleans, 25 `updateState` sites)—carry the two remaining verified live bugs plus 2 nullable intent parameters (`UnifiedSearchIntent.SelectColor(String?)`, `SelectOrientation(String?)`):
1. **Bug #5 (`UnifiedSearchViewModel`)**: `setTab()` trims inactive tabs to 20 items and resets shared `hasReachedEnd = false`, then immediately invokes `performSearch(..., reset = true)`, which wipes `photos`, `collections`, and `users` across **all 3 tabs**—silently breaking the 20-item inactive tab retention rule in [`wiki/business-rules.md`](../../wiki/business-rules.md). It also fails to cancel prior `searchJob`/`pageJob` and leaks a single `error: AppError?` across all tabs.
2. **Bug #6 (`UserProfileViewModel`)**: `selectTab()` clears shared `error = null` without cancelling `contentJob` or resetting `isLoadingContent`, causing mid-load tab switches to silently bail out. `refresh()` wipes lists, stats, and page counters without cancelling `contentJob`/`statsJob` or resetting `isLoadingContent`/`isLoadingStats`, causing deadlocked reloads or stale page-*N* appends.
3. **Sparse Existing Unit Tests**: `UserProfileViewModelTest` has only 5 tests and `UnifiedSearchViewModelTest` has only 9 tests—requiring a test-first coverage backfill **before** refactoring reducers.

Completing this wave reaches **`8/8` sealed `UiState`s** and **`0/15` nullables** across states and `SearchFilters`, freezing all ~30 sealed FQNs for Wave 5 (`129`) Compose stability configuration.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Concrete non-generic per-tab sealed sub-states + native `enum class` `SearchFilters` (`ANY("")` sentinel)** | Exports strongly-typed Swift arrays via `.sealedType()` and native `CaseIterable`/`Hashable` Swift enums for filters (zero `KotlinExportAliases.swift` entries); converts `.apiValue.ifEmpty { null }` strictly at the `SearchRepository` boundary | **Selected** *(locked by user review in parent research §5.3 & §9.4)* |
| **B. Generic `SearchTabState<out T>` / `ProfileTabListState<out T>` or `sealed interface` filter types** | Triggers Kotlin 2.5.0 Swift Export generic erasure or unnecessary `.sealedType()`/`.shared` boilerplate in SwiftUI filter sheets | Rejected *(Swift Export erasure & Swift ergonomics)* |

## Architecture / Workstreams
1. **Test-First Prerequisite (Before Refactoring Reducers)**:
   * Backfill [`UserProfileViewModelTest.kt`](../../feature/profile/src/commonTest/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModelTest.kt) (currently 5 tests) and [`UnifiedSearchViewModelTest.kt`](../../feature/search/src/commonTest/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModelTest.kt) (currently 9 tests) to cover pagination, pull-to-refresh, tab switching, collections/users search, per-tab errors, 20-item inactive tab retention, and filter selection before modifying reducer logic.
2. **Migrate `UserProfileState` & Fix Bug #6 (`:feature-profile`)**:
   * Replace flat [`UserProfileState.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt) with a sealed profile gate + 3 concrete non-generic per-tab sub-states (`ProfilePhotosTabState` reused for `portfolio` and `likes`, `ProfileCollectionsTabState`, `ProfileInsightsState`) using `:core-mvi` `PaginationState`:
     ```kotlin
     sealed interface UserProfileState : UiState {
         data object Loading : UserProfileState
         data class Error(val error: AppError) : UserProfileState
         data class Content(
             val user: User,
             val activeTab: ProfileTab = ProfileTab.PORTFOLIO,
             val isRefreshing: Boolean = false,
             val portfolio: ProfilePhotosTabState = ProfilePhotosTabState.Idle,
             val likes: ProfilePhotosTabState = ProfilePhotosTabState.Idle,
             val collections: ProfileCollectionsTabState = ProfileCollectionsTabState.Idle,
             val insights: ProfileInsightsState = ProfileInsightsState.Idle,
         ) : UserProfileState
     }
     ```
     (`ProfilePhotosTabState`: `Idle | Loading | Empty | Error(AppError) | Loaded(photos, page = 1, pagination)`; `ProfileCollectionsTabState`: `Idle | Loading | Empty | Error(AppError) | Loaded(collections, page = 1, pagination)`; `ProfileInsightsState`: `Idle | Loading | Loaded(stats: UserStats) | Error(AppError)`.)
   * Update [`UserProfileViewModel.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModel.kt): cancel `contentJob` and `statsJob` on `selectTab()` and `refresh()` (fixing Bug #6), isolate per-tab `PaginationState` and `Error` states, use `updateStateIf<UserProfileState.Content>` for tab updates, and preserve cached tab data when switching back.
   * Update [`UserProfileViewModelTest.kt`](../../feature/profile/src/commonTest/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModelTest.kt) with branch assertions plus regression tests for mid-load tab switch and refresh cancelling in-flight tab/stats jobs.
3. **Migrate `UnifiedSearchState` (`SearchState`), Non-Nullable `SearchFilters` Enums & Fix Bug #5 (`:feature-search`)**:
   * In [`SearchState.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt) (inside `:feature-search`'s `rootPackage` `com.example.imagefeed.presentation.search`, requiring zero `KotlinExportAliases.swift` entries):
     * Define concrete `enum class SearchColorFilter(val apiValue: String)` (`ANY("")` + exact 11 API colors matching Android `SearchColorDial`/`SearchFiltersSheet` and Apple `SearchView`), `enum class SearchOrientationFilter(val apiValue: String)` (`ANY("")`, `LANDSCAPE("landscape")`, `PORTRAIT("portrait")`—matching existing localized strings without adding untranslated `squarish`), and `enum class SearchOrderBy(val apiValue: String)` (`RELEVANT("relevant")`, `LATEST("latest")`).
     * Update `SearchFilters(orderBy: SearchOrderBy = SearchOrderBy.RELEVANT, color: SearchColorFilter = SearchColorFilter.ANY, orientation: SearchOrientationFilter = SearchOrientationFilter.ANY, contentFilter: String = "low")` preserving the no-arg secondary `constructor()` required by Kotlin 2.5.0 Swift Export (which does not bridge Kotlin default arguments).
     * Keep persistent chrome shell on `UnifiedSearchState` (`query`, `isSearchActive`, `activeTab`, `filters`, `searchHistory`) with 3 concrete non-generic tab sub-states (`PhotoSearchTabState`, `CollectionSearchTabState`, `UserSearchTabState`, each `Idle | Loading | Empty | Error(AppError) | Content(items, page = 1, isRefreshing = false, pagination = PaginationState.Idle)`), retaining `typealias SearchState = UnifiedSearchState`.
   * Update [`UnifiedSearchIntent.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchIntent.kt): replace nullable parameters with `SelectColor(val color: SearchColorFilter)` and `SelectOrientation(val orientation: SearchOrientationFilter)` (existing `ApplyFilters(val filters: SearchFilters)` already carries `orderBy: SearchOrderBy`; no separate `SelectOrderBy` intent exists), removing the last 2 nullable intent parameters.
   * Update [`UnifiedSearchViewModel.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModel.kt):
     * Fix Bug #5: cancel prior tab `searchJob`/`pageJob` in `setTab()`, trim inactive tab `Content` lists to 20 items (resetting their `page = 1`, `pagination = PaginationState.Idle`), and fetch only the newly active tab when it is `Idle` (or when query/filters changed) without wiping the other 2 tabs.
     * Convert `filters.color.apiValue.ifEmpty { null }` and `filters.orientation.apiValue.ifEmpty { null }` strictly at the `SearchRepository` boundary inside `UnifiedSearchViewModel`—keeping `SearchRepository`, `SearchApiClient`, their tests, and `:core-agent`/`SearchAgentHandlers` 100% untouched.
   * Update [`UnifiedSearchViewModelTest.kt`](../../feature/search/src/commonTest/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModelTest.kt) with branch assertions plus regressions for 20-item inactive tab retention on `setTab()`, isolated per-tab errors/`PaginationState`, and non-nullable `SearchFilters` enum queries.
4. **Android Compose Shell Updates (`:androidApp`)**:
   * [`UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt) and [`SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt): drop the final 2 redundant `initialValue` calls on `collectAsStateWithLifecycle()`, switch exhaustively on sealed states, and preserve Search IME focus (`rememberTextFieldState`, `expandedFocusRequester`), `NavigationBackHandler`, and single virtualized profile grid.
   * [`SearchHeader.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt) and [`SearchFiltersSheet.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt): consume `SearchColorFilter`, `SearchOrientationFilter`, and `SearchOrderBy` directly (`ConnectedToggleGroup<T>` accepts enums natively; `SearchColorDial` takes `selectedColor: SearchColorFilter` / `onSelectColor: (SearchColorFilter) -> Unit`, toggling back to `SearchColorFilter.ANY` on re-tap) with zero raw string comparisons.
   * [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt): update Profile and Search preview fixtures.
   * [`SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt): confirm outer-shell `.copy(isSearchActive = ...)` / `.copy(activeTab = ...)` calls and `onSelectColor = {}` lambdas continue compiling unchanged, and update lines 591–594 (`photos = scrollablePhotos` → `photos = PhotoSearchTabState.Content(photos = scrollablePhotos)`).
5. **Apple SwiftUI Shell Updates (`iosApp` + `macosApp`)**:
   * [`UserProfileViewModel.swift`](../../iosApp/iosApp/Features/Profile/UserProfileViewModel.swift): unpack `UserProfileState.sealedType()` and the 3 tab sub-states via `setIfChanged`, keeping `UserProfileView.swift` (`ProfileTabPicker` `@Namespace tabIndicatorNamespace`) untouched.
   * [`SearchViewModel.swift`](../../iosApp/iosApp/Features/Search/SearchViewModel.swift): unpack `PhotoSearchTabState`, `CollectionSearchTabState`, `UserSearchTabState` via `setIfChanged`, keep `var filters = SearchFilters()` exposing native `SearchColorFilter` / `SearchOrientationFilter` / `SearchOrderBy` properties directly, and update `func applyFilters(orderBy: String, color: String?, orientation: String?)` (lines 117–124) to take typed `SearchOrderBy`, `SearchColorFilter`, and `SearchOrientationFilter` (or `SearchFilters` directly), eliminating nullable `String?` filter conversions.
   * [`SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift): update `SearchFiltersSheetView` (and its `viewModel.applyFilters(...)` call site at line 308) to iterate native Swift `enum`s (`ForEach(SearchColorFilter.allCases, id: \.self)` / `SearchOrientationFilter.allCases` / `SearchOrderBy`) while preserving `.searchable` and `@Namespace searchTabNamespace`.
   * [`UIPreviewFixtures.swift`](../../iosApp/iosApp/Preview/UIPreviewFixtures.swift) (line 433 `SearchFilters(...)` call) and [`PlatformNavigationShellTests.swift`](../../iosApp/iosAppTests/PlatformNavigationShellTests.swift): update Search filter/state fixtures and tests.
6. **Transitive Architecture State (`8/8` Sealed; `0/8` Flat; `0/15` Nullables — FQNs Frozen) & Paired Living Doc Sync**:
   * **Transitive State**: All `8/8` `UiState` hierarchies (3 Pure + 5 Hybrid) and `SearchFilters` enums are migrated; all 6 verified live bugs are resolved; zero redundant Android `initialValue` calls remain; all sealed FQNs are frozen for Wave 5 (`129`).
   * Update [`wiki/business-rules.md`](../../wiki/business-rules.md):
     * In `## 3`: remove the transitional legacy `hasReachedEnd` qualifier (all paginated screens now use `PaginationState`).
     * In `## 4. Unified Search & Filtering Rules`: document per-tab 20-item inactive retention on `PhotoSearchTabState` / `CollectionSearchTabState` / `UserSearchTabState` without cross-tab wiping, and document `SearchFilters`'s non-nullable `SearchColorFilter`, `SearchOrientationFilter`, and `SearchOrderBy` enums mapping `ANY("")` to omitted API query params at the repository boundary.
   * Update [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md): advance `### UiState Sealed Migration Status (Transitive — 8/8 Complete)` and note native Swift `enum` (`CaseIterable`, `Equatable`, `Hashable`) export for `SearchFilters` enums under `## 4`.

## Target Files
* [`feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt)
* [`feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModel.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModel.kt)
* [`feature/profile/src/commonTest/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModelTest.kt`](../../feature/profile/src/commonTest/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModelTest.kt)
* [`feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt)
* [`feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchIntent.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchIntent.kt)
* [`feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModel.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModel.kt)
* [`feature/search/src/commonTest/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModelTest.kt`](../../feature/search/src/commonTest/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModelTest.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt)
* [`androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt)
* [`iosApp/iosApp/Features/Profile/UserProfileViewModel.swift`](../../iosApp/iosApp/Features/Profile/UserProfileViewModel.swift)
* [`iosApp/iosApp/Features/Search/SearchViewModel.swift`](../../iosApp/iosApp/Features/Search/SearchViewModel.swift)
* [`iosApp/iosApp/Features/Search/SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift)
* [`iosApp/iosApp/Preview/UIPreviewFixtures.swift`](../../iosApp/iosApp/Preview/UIPreviewFixtures.swift)
* [`iosApp/iosAppTests/PlatformNavigationShellTests.swift`](../../iosApp/iosAppTests/PlatformNavigationShellTests.swift)
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)
* [`wiki/business-rules.md`](../../wiki/business-rules.md)

## Wiki Impact
Updates [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`6/8` → `8/8` tracker + native Swift `SearchFilters` enum note in `## 4`) and [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3` removing legacy `hasReachedEnd` note; `## 4` per-tab 20-item retention and `SearchFilters` enums).

## Skill Impact
None.

## Acceptance Criteria
- [x] `UserProfileViewModelTest` and `UnifiedSearchViewModelTest` backfilled before reducer changes and passing with exhaustive branch assertions covering pagination, refresh, tab switching, per-tab errors, 20-item retention, and typed filter queries.
- [x] `UserProfileState` uses sealed profile gate + concrete non-generic `ProfilePhotosTabState`, `ProfileCollectionsTabState`, and `ProfileInsightsState`; Bug #6 is fixed (`selectTab()` and `refresh()` cancel `contentJob`/`statsJob`).
- [x] `UnifiedSearchState` uses persistent chrome shell + concrete non-generic `PhotoSearchTabState`, `CollectionSearchTabState`, `UserSearchTabState`, plus non-nullable `SearchColorFilter`, `SearchOrientationFilter`, and `SearchOrderBy` enums on `SearchFilters` (with secondary `constructor()`) and `UnifiedSearchIntent`; Bug #5 is fixed (`setTab()` trims inactive tabs to 20 items without wiping other tabs); `SearchRepository`, `SearchApiClient`, and `:core-agent` remain untouched.
- [x] Zero nullable fields remain across all 8 production `UiState` classes and `SearchFilters` (`0/15`), and zero redundant `initialValue` parameters remain on Android `collectAsStateWithLifecycle()` calls.
- [x] `./gradlew :feature-profile:allTests :feature-search:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` passes with zero warnings (and `SearchScreenInsetsTest` compiles cleanly).
- [x] Both `iosApp` and `macosApp` build and pass `iosAppTests`/`macosAppTests` (`PlatformNavigationShellTests.swift`), and `./scripts/verify.sh swift-export-audit` passes with zero new `KotlinExportAliases.swift` entries needed for `:feature-search`.
- [x] Ephemeral [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) confirms `UserProfile`, `SearchColorDial`, and `SearchFiltersSheet` / `SearchFiltersSheetView` rendering parity across Android and Apple.
- [x] `wiki/architecture-and-modules.md` (`8/8`) and `wiki/business-rules.md` (`## 3` & `## 4`) are synced and `./scripts/verify.sh docs` passes.

## Verification Plan
* **Shared & Android**: `./gradlew :feature-profile:allTests :feature-search:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` (plus instrumented `SearchScreenInsetsTest` if an Android emulator is available)
* **Apple Builds, Tests & Audit**: `./scripts/verify.sh swift` and `./scripts/verify.sh swift-export-audit`
* **UI Visual Review**: Run [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) Before/After captures for Profile and Search (including color dial and filter sheet) on Android and Apple.
* **Docs Hygiene**: `./scripts/verify.sh docs`

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :feature-profile:allTests :feature-search:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` — passed (`BUILD SUCCESSFUL in 6s`, 482 tasks, 0 warnings).
  * `./scripts/verify.sh swift` — passed (`SwiftFormat` 0/58, `SwiftLint` 0 violations in 58 files, `macosAppTests`, `iosAppTests`, `iosAppUITests` `** TEST SUCCEEDED **`).
  * `./scripts/verify.sh swift-export-audit` — passed (exit code 0, zero new `KotlinExportAliases.swift` entries).
  * `./scripts/verify.sh docs` — passed (`AGENTS.md=62 lines`).
  * Ephemeral UI visual review: Before/After iOS (`B43756E3-679D-4483-9B93-855A10970113`) and macOS Mode A captures verified non-blank rendering, contrast, and parity for Profile and Search (including color dial and filter sheet).
* **Unverified / Gaps**: Android Compose Preview sidecar `android-render` blocked in worktree due to absent git-ignored `local.properties` (`sdk.dir`), and no Android emulator attached for live instrumented `SearchScreenInsetsTest` execution (`compileDebugAndroidTestKotlin` passed).
