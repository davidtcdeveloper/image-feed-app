# UiState Sealed Class Migration — Architectural Evaluation & Phased Rollout Blueprint

* **Status:** Decomposed
* **Date:** 2026-12-26
* **Source:** Internal architectural evaluation (`/swarm`)
* **Scope:** `:core-mvi`, all 6 `:feature-*` modules (8 `UiState` subclasses + `SearchFilters` non-nullable enums), `:shared` Swift Export, `build-logic` (`config/compose/stability.conf`), `androidApp`, `:android-core-ui`, `:android-feature-details`, `iosApp`, `macosApp`, living wiki & agent skills
* **Child Specs:**
  * Wave 0 — [`124_mvi_sealed_state_foundation.md`](../archive/124_mvi_sealed_state_foundation.md) (`Depends On: None`)
  * Wave 1 — [`125_sealed_uistate_canaries_favorites_random.md`](../archive/125_sealed_uistate_canaries_favorites_random.md) (`Depends On: 124`)
  * Wave 2 — [`126_sealed_uistate_paginated_feeds.md`](../archive/126_sealed_uistate_paginated_feeds.md) (`Depends On: 125`)
  * Wave 3 — [`127_sealed_uistate_details_and_collection_detail.md`](../archive/127_sealed_uistate_details_and_collection_detail.md) (`Depends On: 126`)
  * Wave 4 — [`128_sealed_uistate_multitab_and_search_filters.md`](../archive/128_sealed_uistate_multitab_and_search_filters.md) (`Depends On: 127`)
  * Wave 5 — [`129_android_compose_stability_configuration.md`](../129_android_compose_stability_configuration.md) (`Depends On: 128`)
  * Wave 6 — [`130_sealed_uistate_finalization_and_adr.md`](../130_sealed_uistate_finalization_and_adr.md) (`Depends On: 129`)

---

## 1. Executive Summary & Architectural Verdict

Migrating the application's shared MVI presentation states from flat `data class` bags of booleans and nullables to sealed hierarchies is **strongly recommended**, **provided we adopt Selective / Hybrid Sealed Modeling (Option C)** rather than either retaining the status quo (Option A) or enforcing blanket pure top-level sealed classes everywhere (Option B).

### Verdict Summary
* **Adopt Pure Top-Level `sealed interface` for the 3 single-stream screens** with zero persistent chrome: [`FavoritesState`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt) (locked to 3 branches: `Loading | Empty | Content(photos)`, preserving Room error snackbar `UiEffect`), [`RandomPhotoState`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt), and [`CollectionsFeedState`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt).
* **Adopt Hybrid Modeling (persistent outer `data class` shell + concrete, non-generic `sealed interface` sub-states) for the 5 multi-dimension / multi-stream screens**: [`FeedState`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt), [`PhotoDetailsState`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt), [`CollectionDetailState`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt) (locked to Hybrid dual-stream with inline retryable header error banner/header parity on Android & Apple), [`UserProfileState`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt), and [`UnifiedSearchState`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt) (`typealias SearchState`, including non-nullable typed `SearchFilters` enums).
* **Keep Kotlin 2.5.0 Native Swift Export Idiomatic & Performant**: All exported sealed `UiState` and sub-state hierarchies MUST be **concrete and non-generic** (`sealed interface` + `data object`/`data class`) to avoid Swift Export generic type erasure, while finite `SearchFilters` options use concrete Kotlin `enum class` types exported as native Swift `enum`s (`CaseIterable`, `Equatable`, `Hashable`). Apple `@Observable` wrappers unpack `.sealedType()` inside `applyState` into granular properties via `setIfChanged`, preserving SwiftUI view invalidation performance and keeping Apple blast radius to **13 files** (10 wrapper/alias/test/fixture files + 3 targeted view updates across `iosApp` and `macosApp` 1:1).
* **Eliminate 6 Verified Live Bugs, All 15 Nullables & Compose Unstability While Protecting Critical UX Invariants**: The current flat states harbor 13 top-level nullables + 2 nested nullables in `SearchFilters` (15 total → **0** after Wave 4) and 25 booleans across 65 properties, causing verified production deadlocks, shared-error clobbering, torn emissions, an infinite iOS skeleton, and wiped search tabs. Hybrid modeling eliminates these illegal states **without** breaking scroll position, pull-to-refresh animations, Search IME focus, `NavigationBackHandler`, Frame-0 hero transitions, zoom canvas state, iOS detented inspector sheets, or SwiftUI `@Namespace` `matchedGeometryEffect` continuity. A dedicated Wave 5 wires a safely scoped `config/compose/stability.conf` via `build-logic` across `:androidApp`, `:android-core-ui`, and `:android-feature-details` once all 8 sealed `UiState` FQNs stabilize.
* **Execute Sequentially & Keep Living Documentation Truthful at Every Transitive Step**: The rollout executes as a strictly **linear 7-spec sequential chain** (Waves 0 → 1 → 2 → 3 → 4 → 5 → 6 Finalization) where every spec explicitly declares `Depends On` its immediate predecessor. Each wave pairs its code changes with explicit updates to [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (hosting a temporary per-screen status table), affected domain wiki pages ([`wiki/business-rules.md`](../../wiki/business-rules.md), [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md)), and lean imperative rules in [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md) and [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md), culminating in Wave 6 cleanup of all transitional scaffolding and recording **ADR-16** in [`wiki/adr-index.md`](../../wiki/adr-index.md).

---

## 2. Complete `UiState` Audit & Verified Live Bugs

### 2.1 Repo-Wide Inventory
Auditing the entire repository confirms **exactly 8 production `UiState` subclasses** across the 6 `:feature-*` modules, plus **1 test-only state** (`TestState` inside [`MviViewModelTest.kt`](../../core/mvi/src/commonTest/kotlin/com/example/imagefeed/presentation/mvi/MviViewModelTest.kt)). No other `UiState` implementations exist (`WidgetPhotoUiState` in [`DailyPhotoWidgetState.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/widget/DailyPhotoWidgetState.kt) is an Android-only Glance `internal sealed interface` that does not implement `UiState`).

| `UiState` Subclass | Module | Props | Top-Level Nullables | Booleans | VM `updateState`/`.copy` Sites | VM `state.value` Reads | `commonTest` Tests (Asserts) | Best-Fit Target Pattern | Risk |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- | :--- |
| [`FavoritesState`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt) | `:feature-favorites` | 2 | 0 | 1 | 2 / 2 | 0 | 4 (10) | **Pure Top-Level Sealed** | Very Low |
| [`RandomPhotoState`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt) | `:feature-feed` | 3 | 2 | 1 | 4 / 4 | 1 | 4 (9) | **Pure Top-Level Sealed** | Very Low |
| [`CollectionsFeedState`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt) | `:feature-collections` | 6 | 1 | 3 | 6 / 6 | 3 | 3 (7) | **Pure Top-Level Sealed** (+ `PaginationState`) | Low-Med |
| [`FeedState`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt) | `:feature-feed` | 9 | 1 | 4 | 10 / 10 | 6 | 4 (6/8 affected) | **Hybrid** (shell + sealed `topics` & `feed`) | Medium |
| [`PhotoDetailsState`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt) | `:feature-details` | 5 | 3 | 2 | 7 / 7 | 3 | 21 (38) | **Hybrid** (`isFavorite` shell + sealed `content`/`detailsSync`/`stats`) | Medium |
| [`CollectionDetailState`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt) | `:feature-collections` | 8 | 2 | 3 | 9 / 9 | 2 | 4 (8) | **Hybrid** (shell + sealed `header` & `photos`) | High |
| [`UserProfileState`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt) | `:feature-profile` | 16 | 3 | 6 | 17 / 17 | 7 | 5 (10) | **Hybrid** (sealed profile gate + concrete per-tab sub-states) | Med-High |
| [`UnifiedSearchState`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt) (`SearchState`) | `:feature-search` | 16 | 1 *(+2 in `SearchFilters`)* | 5 | 25 / 28 *(+2 filter copies)* | 17 | 9 (21) | **Hybrid** (persistent chrome shell + concrete per-tab sub-states + non-nullable `SearchFilters` enums) | High |
| **Total (8 production states)** | **6 modules** | **65** | **13** *(+2 nested → 0 target)* | **25** | **80 / 83** | **39** | **54 (109+)** | **3 Pure Sealed / 5 Hybrid** | — |

> [!NOTE]
> `MviViewModelTest.TestState` in [`MviViewModelTest.kt`](../../core/mvi/src/commonTest/kotlin/com/example/imagefeed/presentation/mvi/MviViewModelTest.kt) requires zero breaking edits; Wave 0 appends 2–3 new tests validating sealed transitions and `updateStateIf<T>` on matching and non-matching branches.

### 2.2 Six Verified Live Bugs Caused by Current Flat States

Direct code inspection verified active bugs across **6 of 8 ViewModels** (plus `state.error!!` force-unwrapping in [`CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt#L221); [`FavoritesViewModel.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModel.kt#L35-L39) surfaces Room read failures via a snackbar `UiEffect` over `Empty`, which is intentionally preserved as 3 branches per Section 9):

1. **`FeedViewModel` — `isLoading` + `isRefreshing` Deadlocks & 3-Way Error Clobbering** ([`FeedViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedViewModel.kt#L56-L166)):
   * `refresh()` (L91) cancels `pageJob` and sets `isRefreshing = true, error = null` without clearing `isLoading = false`. If refresh fails (L120–124), `isLoading` stays permanently `true`, silently blocking `loadNextPage()` (L133).
   * `selectTopic()` (L72–81) resets `isLoading = false` but forgets `isRefreshing = false`; switching topics mid-refresh leaves `isRefreshing = true`, causing the immediate `loadNextPage()` (L83) to bail out silently.
   * A single `error: AppError?` is shared across `loadTopics` (L58), `refresh` (L122), and `loadNextPage` (L165): a topic-load failure triggers full-screen `ErrorView` in [`FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt#L256) and [`PhotosFeedView.swift`](../../iosApp/iosApp/Features/Feed/PhotosFeedView.swift#L60) even while photos are healthy/loading.
2. **`RandomPhotoViewModel` — Torn 2-Step Empty Emission & Stale `photo` + `error`** ([`RandomPhotoViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModel.kt#L46-L76)):
   * When `photos.firstOrNull()` is `null` (L53–65), the VM emits an intermediate `Idle`-looking state (`photo = null, isLoading = false, error = null`) before emitting `error = AppError.NotFound` on the next line.
   * Retry and failure paths (L46, L71–76) never clear a previously loaded `photo`, allowing simultaneous `photo != null && error != null`. In [`FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift#L165-L174), `if let photo = state.photo` precedes `else if let error = state.error`, which would misfire on VM reuse.
3. **`CollectionsFeedViewModel` — Refresh Deadlock & Retry-From-Error Blank-Grid Flash** ([`CollectionsFeedViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModel.kt#L35-L71)):
   * `refresh()` (L35) cancels `pageJob` and sets `isRefreshing = true, error = null` without resetting `isLoading = false`; if refresh fails (L57–62), `isLoading` stays stuck `true` and permanently blocks `loadNextPage()` (L71).
   * Tapping Retry in `ErrorView` invokes `onRefresh` ([`CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt#L221), [`CollectionsFeedView.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedView.swift#L77)), which sets `isRefreshing = true, error = null` (NOT `isLoading = true`), causing both loading and error UI branches to evaluate false and flashing an empty grid during retry.
4. **`CollectionDetailViewModel` — Uncancelled `photosJob` Refresh Race & Android/Apple Header-Error Divergence** ([`CollectionDetailViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt#L32-L127)):
   * `refresh()` (L114–127) clears `photos = emptyList(), photosPage = 1, hasReachedEnd = false` **without cancelling `photosJob` or resetting `isLoadingPhotos`**. If a page fetch is in flight, `loadNextPhotosPage()` bails out at L78 while the stale `photosJob` appends page *N* onto the freshly wiped list.
   * `headerJob` and `photosJob` run concurrently and share `error: AppError?` (a successful photo page wipes a header failure). On header failure, Android ([`CollectionDetailScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt#L230-L323)) drops its spinner and renders a blank 300dp gray box, while Apple ([`CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift#L50)) gates the entire screen on `viewModel.collection != nil` and remains **stuck on `skeletonView` forever**. Meanwhile `getRelatedCollections()` (L61) still runs even if `getCollection()` failed.
5. **`UnifiedSearchViewModel` — `setTab()` Wiping All 3 Tabs & Shared `hasReachedEnd`/`error`** ([`UnifiedSearchViewModel.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModel.kt#L98-L145)):
   * `setTab()` trims inactive tabs to 20 items (L98–120) and resets the shared `hasReachedEnd = false` (L133), then immediately invokes `performSearch(..., reset = true)` (L145), which wipes `photos`, `collections`, and `users` across **all 3 tabs** (L362–364)—silently breaking the 20-item tab retention rule documented in [`wiki/business-rules.md`](../../wiki/business-rules.md).
   * `setTab()` does not cancel prior `searchJob`/`pageJob`, and a single `error: AppError?` leaks across all 3 tabs.
6. **`UserProfileViewModel` — `selectTab()` `isLoadingContent` Deadlock & `refresh()` Uncancelled-Job Race** ([`UserProfileViewModel.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModel.kt#L112-L305)):
   * `selectTab()` (L112) clears shared `error = null` (hiding prior tab failures) but never cancels `contentJob` or resets `isLoadingContent`; switching tabs mid-load causes the new tab's `if (currentState.isLoadingContent ...)` guard (L182/218/254) to silently bail out.
   * `refresh()` (L288–305) wipes lists, stats, and page counters and calls `loadProfile()` without cancelling `contentJob`/`statsJob` or resetting `isLoadingContent`/`isLoadingStats`, causing deadlocked tab reloads or stale page-*N* appends onto a wiped list.

---

## 3. Architecture Analysis (Current vs. Target State)

### 3.1 Current Module-Layer Topology & Boundary Breakdowns
The codebase follows strict vertical feature modularization ([`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)):
* **`:core-mvi`** ([`core/mvi/build.gradle.kts`](../../core/mvi/build.gradle.kts)) depends strictly on `androidx.lifecycle.viewmodel` and `kotlinx.coroutines.core` (intentionally decoupled from `:core-model`). [`UiState.kt`](../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/UiState.kt) is an empty marker interface; [`MviViewModel.kt`](../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt) exposes `state: StateFlow<S>`, `effects: Flow<E>`, `dispatch(I)`, `updateState((S) -> S)`, `sendEffect(E)`, and `clear()`.
* **6 `:feature-*` modules** own the 8 flat `data class` states, Metro `@Inject`/`@AssistedInject` ViewModels, repositories, and `commonTest` suites.
* **`:shared` Umbrella & Kotlin 2.5.0 Native Swift Export** ([`shared/build.gradle.kts`](../../shared/build.gradle.kts)): Compiles Metro's `ApplicationGraph` and exports 9 explicit Swift modules (`Shared`, `CoreModel`, `CoreMvi`, `FeatureFeed`, `FeatureDetails`, `FeatureFavorites`, `FeatureSearch`, `FeatureCollections`, `FeatureProfile`) via `ExperimentalSwiftExportDsl` (`:shared:embedSwiftExportForXcode`) for `iosArm64`, `iosSimulatorArm64`, and `macosArm64` under Swift 6.0 strict concurrency (`SWIFT_STRICT_CONCURRENCY: complete` in [`iosApp/project.yml`](../../iosApp/project.yml)). **The project does NOT use SKIE, KMP-NativeCoroutines, or Objective-C frameworks.** Types outside a module's `rootPackage` (such as `RandomPhotoState` and `CollectionDetailState`) are aliased centrally in [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift).
* **Android Compose Shell (`:androidApp` + `:android-feature-details`)**: Navigation 3 entries ([`NavigationSections.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/navigation/NavigationSections.kt), [`MainActivity.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt)) collect state via `viewModel.state.collectAsStateWithLifecycle(initialValue = XxxState())` — redundantly passing default flat constructors to a `StateFlow` that already holds `.value` — and pass entire flat states into Compose screens. Because `:core-model` and `:feature-*` do not depend on Compose runtime and no `composeCompiler { stabilityConfigurationFiles }` is configured, all 8 `UiState` classes hold `List<T>` and are inferred **Unstable** (Strong Skipping falls back to reference equality `===`).
* **Apple SwiftUI Shell (`iosApp` + `macosApp`, shared `iosApp/iosApp/` source tree)**: 7 `@MainActor @Observable final class` wrappers attach [`MviObservation.swift`](../../iosApp/iosApp/Features/Common/MviObservation.swift), which synchronously casts `initialRawState as? State` and collects `state.asAsyncSequence()` / `effects.asAsyncSequence()`, then unpacks fields via `setIfChanged(\.prop, to: ...)` inside `applyState`. Because `macosApp` compiles the exact same `iosApp/iosApp` source tree (`macosAppTests` compiles `iosAppTests`), every Swift change affects iOS 18+ and macOS 15+ 1:1.

#### Diagram 1 — Current Architecture State & Live Failure Zones
*Current module and state-flow topology showing all 8 flat `data class` `UiState` models across 6 `:feature-*` modules, Kotlin 2.5.0 Swift Export, Android/Apple shells, and the verified live failure zones.*

```mermaid
flowchart TD
    subgraph sg_core ["Core MVI (:core-mvi)"]
        UiStateMarker["interface UiState\n(empty marker)"]
        MviVM["MviViewModel\nStateFlow + UiEffect Flow\nupdateState via flat .copy()"]
        UiStateMarker --> MviVM
    end

    subgraph sg_features ["6 Feature Modules — 8 Flat data class UiStates (13 Top-Level Nullables, 25 Booleans)"]
        F_Feed[":feature-feed\nFeedState (9 fields: 1 null, 4 bool)\nRandomPhotoState (3 fields: 2 null, 1 bool)"]
        F_Fav[":feature-favorites\nFavoritesState (2 fields: 0 null, 1 bool)"]
        F_Col[":feature-collections\nCollectionsFeedState (6 fields: 1 null, 3 bool)\nCollectionDetailState (8 fields: 2 null, 3 bool)"]
        F_Det[":feature-details\nPhotoDetailsState (5 fields: 3 null, 2 bool)"]
        F_Prof[":feature-profile\nUserProfileState (16 fields: 3 null, 6 bool)"]
        F_Search[":feature-search\nUnifiedSearchState / SearchState\n(16 fields: 1+2 null, 5 bool)"]
    end

    subgraph sg_bugs ["Verified Live Failure Zones (6 of 8 ViewModels)"]
        BugDeadlock["Deadlocks and Uncancelled Races\n- Feed/CollectionsFeed: isLoading + isRefreshing deadlock\n- CollectionDetail/Profile: refresh() uncancelled jobs\n- Profile: selectTab() isLoadingContent deadlock\n- RandomPhoto: torn 2-step empty emission"]
        BugClobber["Shared Error Clobbering and Tab Wipes\n- Feed: 3-way error clobber (topics/refresh/page)\n- CollectionDetail: photos success wipes header error\n- UnifiedSearch: setTab() wipes all 3 tabs\n- Favorites: DB error collapsed into Empty"]
    end

    subgraph sg_export ["Shared Umbrella (:shared)"]
        SwiftExport["Kotlin 2.5.0 Native Swift Export\n9 Swift modules + KotlinExportAliases.swift\n(No SKIE, Swift 6 strict concurrency)"]
    end

    subgraph sg_android ["Android Compose Shell (:androidApp + :android-feature-details)"]
        AndCollect["7 Screens: collectAsStateWithLifecycle(initialValue = XxxState())\nMainActivity reads RandomPhotoState directly"]
        AndBug["Android UI Symptoms\n- state.error!! force-unwrap (CollectionsFeedScreen)\n- Blank 300dp box on CollectionDetail header error\n- Retry-from-error empty grid flash"]
        AndCollect --> AndBug
    end

    subgraph sg_apple ["Apple Shell (iosApp + macosApp Shared Swift Tree)"]
        AppleObs["MviObservation.swift (rawState as? State)\n7 @Observable *ViewModel.swift wrappers (setIfChanged)"]
        AppleBug["Apple UI Symptoms\n- CollectionDetailView stuck on infinite skeleton\n- FeedViewModel stale photo checked before error\n- CollectionsFeedView retry-from-error empty flash"]
        AppleObs --> AppleBug
    end

    MviVM --> F_Feed
    MviVM --> F_Fav
    MviVM --> F_Col
    MviVM --> F_Det
    MviVM --> F_Prof
    MviVM --> F_Search

    F_Feed -.-> BugDeadlock
    F_Col -.-> BugDeadlock
    F_Prof -.-> BugDeadlock
    F_Feed -.-> BugClobber
    F_Col -.-> BugClobber
    F_Search -.-> BugClobber
    F_Fav -.-> BugClobber

    sg_features --> AndCollect
    sg_features --> SwiftExport
    SwiftExport --> AppleObs

    classDef bug fill:#fdecea,stroke:#c62828,stroke-width:2px,color:#7f1d1d
    class BugDeadlock,BugClobber,AndBug,AppleBug bug
```

### 3.2 Target Selective / Hybrid Architecture & Invariant Restoration
The target architecture restores type-level phase safety while preserving every platform UX invariant and [`AGENTS.md`](../../AGENTS.md) boundary:

1. **`:core-mvi` Foundation (Zero Breaking API Changes)**:
   * Adds a non-generic, error-less `sealed interface PaginationState { data object Idle; data object Loading; data object EndReached }`, keeping `:core-mvi` decoupled from `:core-model` (transient pagination errors remain on `UiEffect` toasts/snackbars and reset pagination to `Idle` so scroll-to-bottom retries cleanly).
   * Adds `protected inline fun <reified T : S> updateStateIf(crossinline transform: (T) -> S)` backed by `@PublishedApi internal fun updateStateRaw(transform: (S) -> S)` (required because Kotlin forbids `protected inline` functions from calling `private _state` or non-inline `protected updateState` across Gradle module boundaries).
   * **Prohibits adding a nullable `currentStateAs<T>(): T?` helper** per [`AGENTS.md`](../../AGENTS.md) Invariant 3 (Non-Nullable APIs); ViewModels use `when (val s = state.value)` or `updateStateIf<T>`.
   * **Silent-Drop Guardrail**: `updateStateIf<Content>` intentionally ignores updates when the state is not in `Content`. Orthogonal reactive streams (such as `PhotoDetailsViewModel.observeFavoriteStatus()`) MUST live on an outer persistent shell rather than using `updateStateIf`.
2. **Kotlin 2.5.0 Swift Export Interop Rules**:
   * **Exhaustive `.sealedType()` Switching Works Natively**: Already verified across 16 call sites in this repository for both `sealed class` (`AppError`, `DailyPhotoResult`, `DecodePhotoResult`) and `sealed interface` (all 7 feature `*Effect`s and `McpInboundFrame`). `data object` branches export as zero-payload enum cases (`.loading`); `data class` branches unwrap via `.value` (`case .content(let s): s.value.photos`).
   * **Mandatory Non-Generic Rule**: Kotlin 2.5.0 Swift Export erases custom generic type parameters (see [`swift_export_migration_plan.md`](archive/swift_export_migration_plan.md)). Therefore, generic sealed sub-states (`SearchTabState<out T>`, `ProfileTabListState<out T>`, `PaginationState<out E>`) are **prohibited** — every exported sealed type must be concrete and non-generic (1–2 nesting levels max).
   * **Native `enum class` for Finite Filter Options (`SearchFilters`)**: Verified via `ProfileTab` ([`UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift)) and `SearchTab` ([`SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift)), Kotlin `enum class` exports as a native Swift `enum` conforming to `CaseIterable` (`allCases`), `Equatable`, and `Hashable`. Using `enum class` (`SearchColorFilter`, `SearchOrientationFilter`, optional `SearchOrderBy`) with non-nullable `val apiValue: String` and sentinel `ANY("")` inside `:feature-search`'s `rootPackage` avoids `.sealedType()`/`.shared` ceremony, enables `ForEach(...allCases, id: \.self)` and `[SearchColorFilter: Color]` maps, and requires zero `KotlinExportAliases.swift` entries.
   * **Granular Apple `@Observable` Unpacking**: Rather than exposing a raw non-`Sendable` Kotlin `UiState` or a monolithic Swift enum directly to SwiftUI views (which would trigger coarse subtree invalidation on every orthogonal field change), Apple `*ViewModel.swift` wrappers switch exhaustively on `state.sealedType()` inside `applyState` and continue updating granular `@Observable` properties via `setIfChanged`. [`MviObservation.swift`](../../iosApp/iosApp/Features/Common/MviObservation.swift) requires **0 edits**. New out-of-`rootPackage` sub-states (`CollectionHeaderState`, `CollectionPhotosState`) are registered in [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift).
3. **Android Compose Stability & Collection Hygiene (In-Scope Wave 5)**:
   * Drop redundant `initialValue = XxxState()` on all 7 Android `viewModel.state.collectAsStateWithLifecycle()` calls as each screen migrates (eliminating coupling to flat default constructors).
   * Hybrid persistent shells enable hoisting narrow chrome slices (e.g., `(topics, selectedTopicSlug)` or `(query, isSearchActive, activeTab, filters)`) so chrome composables skip recomposition during feed pagination.
   * **Dedicated Wave 5 Compose `stabilityConfigurationFiles`**: Once Wave 4 freezes all 8 sealed `UiState` and sub-state FQNs, Wave 5 introduces a shared `config/compose/stability.conf` wired via `build-logic` (`AndroidApplicationConventionPlugin` and `AndroidComposeLibraryConventionPlugin`, using Kotlin 2.5.0's plural `stabilityConfigurationFiles: ListProperty<RegularFile>` + opt-in `-PcomposeCompilerReports=true` reporting) across `:androidApp`, `:android-core-ui`, and `:android-feature-details`. Strictly scoped entries promote immutable `:core-model` / `UiState` snapshot types to Compose `stable` (unlocking structural `.equals()` skippability) while explicitly prohibiting unsafe broad wildcards (`model.**`, `presentation.**`) and global `kotlin.collections.List` declarations (detailed in Section 5.4).
4. **Protected Cross-Platform UX Invariants**:
   * **Scroll Position & Pull-to-Refresh**: Keeping `isRefreshing` and `pagination: PaginationState` inside `Content` keeps Compose `LazyVerticalStaggeredGrid` / `SatinPullToRefreshBox` / `rememberSaveable selectedPhotoId` and SwiftUI `ScrollView` / `.refreshable` / `.staggeredReveal` mounted during refresh and page-2 loads.
   * **Search IME Focus & Predictive Back**: Keeping `query`, `isSearchActive`, `activeTab`, `filters`, and `searchHistory` on `UnifiedSearchState`'s outer shell protects Compose `rememberTextFieldState`, `expandedFocusRequester`, `NavigationBackHandler`, [`SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt) (5 `.copy()` calls keep compiling), and SwiftUI `.searchable` + `@Namespace searchTabNamespace` continuity.
   * **Frame-0 Hero, Zoom Canvas & Detented Sheet**: [`PhotoDetailsViewModel.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt#L27-L29) injects `NavigationPreviewCache` to seed `PhotoDetailsContent.Ready(photo, detailsSync = Loading, stats = Loading)` synchronously on Frame 0, keeping Compose `Modifier.sharedElement` / `bottomSheetState` / pinch-zoom and Apple `.navigationTransition(.zoom)` / `.presentationDetents([.fraction(0.35), .fraction(0.70), .large])` mounted while details and stats hydrate.
   * **Dual-Stream Header-Error Resilience (`CollectionDetail`)**: [`CollectionDetailViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt#L17-L22) does **not** inject `NavigationPreviewCache` or synchronously seed Frame-0 `collection`; its `header` and `photos` streams load concurrently via `headerJob` and `photosJob` (and `CollectionDetailView.swift`'s `matchedTransitionSource` is for outbound curator profile transitions). Locking `CollectionDetail` to Hybrid dual-stream with an **inline retryable header error banner/header** on both Android (`CollectionDetailScreen`) and Apple (`CollectionDetailView`) guarantees `CollectionPhotosState.Content` remains visible and scrollable even when `header` fails.
   * **Tab Pill `@Namespace` Continuity**: Persistent chrome keeps `FeedCategoryBar` (`@State scrollCoordinator` + `@Namespace categoryNamespace` in [`PhotosFeedView.swift`](../../iosApp/iosApp/Features/Feed/PhotosFeedView.swift)) and `ProfileTabPicker` (`@Namespace tabIndicatorNamespace` in [`UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift)) mounted across state transitions.

#### Diagram 2 — Target Selective / Hybrid Architecture State
*Target architecture splitting 3 pure top-level sealed states from 5 hybrid persistent-shell states, bridged via Kotlin 2.5.0 Swift Export (`.sealedType()` + native filter `enum`s) into granular `@Observable` Apple wrappers and `stability.conf`-backed Android Compose screens.*

```mermaid
flowchart TD
    subgraph sg_core_t ["Core MVI Foundation (:core-mvi — Decoupled from :core-model)"]
        T_UiState["interface UiState (unchanged)"]
        T_Pag["sealed interface PaginationState\nIdle | Loading | EndReached\n(non-generic, errors via UiEffect)"]
        T_VM["MviViewModel\nupdateStateIf via @PublishedApi internal updateStateRaw\n(No nullable currentStateAs helper)"]
        T_UiState --> T_VM
        T_Pag -.-> T_VM
    end

    subgraph sg_pure ["Pure Top-Level Sealed (3 Features — Zero Persistent Chrome)"]
        P_Fav["FavoritesState (3 Branches)\nLoading | Empty | Content(photos)\nRoom errors stay on snackbar UiEffect"]
        P_Rand["RandomPhotoState\nIdle | Loading | Loaded(photo) | Error(AppError)"]
        P_Cols["CollectionsFeedState\nLoading | Empty | Error(AppError)\nContent(collections, page, isRefreshing, pagination)"]
    end

    subgraph sg_hybrid ["Hybrid: Persistent Shell + Concrete Non-Generic Sealed Sub-States (5 Features)"]
        H_Feed["FeedState\nShell: selectedTopicSlug\nSealed: TopicsState + FeedContentState"]
        H_Det["PhotoDetailsState\nShell: isFavorite\nSealed: PhotoDetailsContent (Ready holds detailsSync, stats)"]
        H_ColDet["CollectionDetailState (Inline Retryable Header Error Parity)\nShell: isRefreshing\nSealed: CollectionHeaderState + CollectionPhotosState"]
        H_Prof["UserProfileState\nSealed Gate: Loading | Error | Content(user, activeTab, isRefreshing)\nConcrete Tabs: ProfilePhotosTabState, ProfileCollectionsTabState, ProfileInsightsState"]
        H_Search["UnifiedSearchState (SearchState)\nShell: query, isSearchActive, activeTab, SearchFilters (non-nullable enums), searchHistory\nConcrete Tabs: Photo / Collection / User SearchTabState"]
    end

    subgraph sg_export_t ["Kotlin 2.5.0 Native Swift Export (:shared)"]
        T_Bridge["Exhaustive .sealedType() Bridge + Native Filter Enums\nStrictly non-generic sealed interfaces (1-2 levels)\nSearchColorFilter / SearchOrientationFilter as Swift CaseIterable enums\nKotlinExportAliases.swift for out-of-rootPackage types"]
    end

    subgraph sg_apple_t ["Apple Shell (iosApp + macosApp — 13 Files Total, 0 MviObservation Edits)"]
        T_AppleVM["7 @Observable *ViewModel.swift Wrappers\nExhaustive switch state.sealedType() in applyState\nUnpacks into granular properties via setIfChanged"]
        T_SwiftUI["SwiftUI Views (iOS 18+ / macOS 15+)\nPreserves ScrollView, .refreshable, detented sheets,\nzoom transitions, inline CollectionDetail header error, and @Namespace"]
        T_AppleVM --> T_SwiftUI
    end

    subgraph sg_android_t ["Android Compose Shell (:androidApp + :android-core-ui + :android-feature-details)"]
        T_AndCollect["collectAsStateWithLifecycle() — redundant initialValue dropped\nExhaustive when on sealed branches (zero !! casts)"]
        T_AndStab["Narrow-Slice Chrome Hoisting + Wave 5 stability.conf\nbuild-logic wires config/compose/stability.conf across 3 Compose modules\nImmutable UiState + :core-model snapshots marked stable (no global List)"]
        T_AndCollect --> T_AndStab
    end

    sg_core_t --> sg_pure
    sg_core_t --> sg_hybrid
    sg_pure --> T_Bridge
    sg_hybrid --> T_Bridge
    T_Bridge --> T_AppleVM
    sg_pure --> T_AndCollect
    sg_hybrid --> T_AndCollect

    classDef pure fill:#e8f5e9,stroke:#2e7d32,stroke-width:2px,color:#1b5e20
    classDef hybrid fill:#e3f2fd,stroke:#1565c0,stroke-width:2px,color:#0d47a1
    class P_Fav,P_Rand,P_Cols pure
    class H_Feed,H_Det,H_ColDet,H_Prof,H_Search hybrid
```

---

## 4. Options Evaluation & Steelman Trade-Off Matrix

| Rubric Dimension | Option A: Status Quo Flat `data class` | Option B: Blanket Pure Top-Level Sealed | Option C: Selective / Hybrid *(Recommended)* |
| :--- | :--- | :--- | :--- |
| **1. Type Safety & Illegal-State Elimination** | **Poor.** 13 top-level nullables + 25 booleans; 6/8 VMs carry verified live bugs/deadlocks that tests missed because invalid combinations compile cleanly. | **Mixed.** Clean for simple screens, but multi-stream screens suffer *N×M* cross-product explosion or duplicate chrome fields across every branch. | **Best.** Makes impossible lifecycle phases unrepresentable per async domain without cross-product explosion. |
| **2. KMP & Kotlin 2.5.0 Swift Export Interop** | **Simple.** Direct flat property reads; zero `.sealedType()` unwrapping. | **Challenging.** Deep monolithic enums bloat SwiftUI views, degrade `@Observable` granularity, and multiply `ExportedKotlinPackages` aliases. | **Best.** Non-generic 1–2 level `sealed interface`s + native `SearchFilters` enums unpacked via `setIfChanged` in Apple wrappers (13 Apple files total, 0 `MviObservation` edits). |
| **3. Compose & SwiftUI UX Preservation** | **Natural but fragile.** Preserves scroll/IME/sheets/heroes at the cost of ad-hoc boolean guards (`isLoading && photos.isEmpty()`) that diverge between platforms. | **High UX risk.** Naive branch swaps destroy `LazyVerticalStaggeredGrid`/`ScrollView` state, dismiss Search IME/focus, drop iOS detented sheets & Frame-0 heroes, and break `matchedGeometryEffect`. | **Best.** Persistent outer shells + in-`Content` refresh/pagination guarantee continuity for scroll, IME, Frame-0 hero, zoom canvas, detents, and tab namespaces. |
| **4. Boilerplate & Reducer Ergonomics** | **Lowest.** Flat `updateState { it.copy(...) }` everywhere. | **High.** Heavy `when` branching, repeated chrome-field forwarding across branches, and `updateStateIf` silent-drop hazard for orthogonal streams. | **Moderate & disciplined.** Outer shell uses standard `.copy()`; gated sub-transitions use `updateStateIf<T>` safely. |
| **5. Testability & Fixture Maintainability** | **Fragile.** Easy `.copy()` fixtures, but assertions inspect flag combinations and overlook contradictory states. | **Verbose.** Exhaustive branch assertions, but breaks `.copy()` UI test fixtures like `SearchScreenInsetsTest.kt`. | **Best.** Exhaustive branch assertions where phases are mutually exclusive; outer-shell `.copy()` keeps UI chrome tests clean. |
| **6. Alignment with `AGENTS.md` Invariants** | **Weak.** Nullable `photo`/`collection`/`user`/`stats`/`error` fields invite `!!` ([`CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt#L221)) and divergent UI guesswork. | **Partial.** Strong on non-nullability, but pushes state reconstruction and chrome preservation onto platform shells. | **Best.** Maximizes non-nullable domain modeling (Invariant 3) while keeping platform shells thin, deterministic, and bug-free (Invariant 1). |

### Steelman Analysis
* **Steelman for Option A (Status Quo):** Zero migration churn across 14 Android feature files and 13 Apple files, minimal reducer ceremony, and existing fine-grained `@Observable` diffs. *Why it loses:* flat bags of booleans and nullables have already produced 6 verified live bugs (deadlocked pagination, wiped search tab caches, infinite iOS skeleton, retry-from-error blank flash, torn random-photo emissions) because the Kotlin compiler cannot guard mutually exclusive invariants across concurrent coroutines.
* **Steelman for Option B (Blanket Pure Top-Level Sealed):** Single uniform mental model (`when (state)` at every screen root) with zero outer-shell properties to forget. *Why it loses:* 5 of 8 screens own genuinely orthogonal concerns (Search IME/filters/tabs, PhotoDetails always-live `isFavorite` + Frame-0 preview + progressive stats, Feed topic strip, concurrent CollectionDetail header/photos, Profile multi-tab caches). Forcing orthogonal axes into one flat top-level sealed class either explodes into *N×M* states or destroys platform view identity.
* **Why Option C (Selective / Hybrid) Wins:** Applies Pure Top-Level Sealed strictly where a screen has one lifecycle axis (3 screens) and Hybrid Persistent Shell + Concrete Non-Generic Sealed Sub-States where screens have orthogonal axes (5 screens), delivering 100% of the bug-elimination and non-nullability benefits (0/15 nullables left across states and `SearchFilters`, plus Wave 5 Compose stability) with zero UX regressions and minimal Apple churn.

---

## 5. Per-Screen Target Designs & State-Machine Diagrams

### 5.1 Shared `:core-mvi` Additions
In [`core/mvi`](../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt):
* `UiState`, `MviViewModel.state`, `effects`, `dispatch`, `updateState`, `sendEffect`, and `clear` retain 100% backward-compatible public signatures.
* Add concrete, non-generic `PaginationState` (no `:core-model` dependency):
```kotlin
sealed interface PaginationState {
    data object Idle : PaginationState
    data object Loading : PaginationState
    data object EndReached : PaginationState
}
```
* Add guarded branch update helper on `MviViewModel<S, I, E>` (without adding a nullable `currentStateAs<T>(): T?` method):
```kotlin
@PublishedApi
internal fun updateStateRaw(transform: (S) -> S) {
    _state.update(transform)
}

protected inline fun <reified T : S> updateStateIf(crossinline transform: (T) -> S) {
    updateStateRaw { current -> if (current is T) transform(current) else current }
}
```
* **Rule**: All sealed branches MUST be `data object` or `data class` (structural equality preserves `MutableStateFlow` conflation). Never use `updateStateIf` for orthogonal streams that must still apply during `Loading`/`Error`.

---

### 5.2 Pure Top-Level Sealed Screens (3 Screens)

1. **`FavoritesState`** ([`feature/favorites`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt)) — Wave 1 Canary *(locked to 3 branches; Room read errors continue surfacing via the existing snackbar `UiEffect`)*:
```kotlin
sealed interface FavoritesState : UiState {
    data object Loading : FavoritesState
    data object Empty : FavoritesState
    data class Content(val photos: List<Photo>) : FavoritesState
}
```
2. **`RandomPhotoState`** ([`feature/feed`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt)) — Wave 1 Canary:
```kotlin
sealed interface RandomPhotoState : UiState {
    data object Idle : RandomPhotoState
    data object Loading : RandomPhotoState
    data class Loaded(val photo: Photo) : RandomPhotoState
    data class Error(val error: AppError) : RandomPhotoState
}
```
3. **`CollectionsFeedState`** ([`feature/collections`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt)) — Wave 2:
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

#### Diagram 3 — Paginated Feed State Machine (`CollectionsFeedState` & `FeedContentState`)
*State transitions proving `Refresh` from `Error`/`Empty` transitions to `Loading` (fixing retry-from-error blank-grid flashes) while `Refresh` from `Content` keeps `Content` mounted (preserving scroll position and cancelling `pageJob` to prevent deadlocks).*

```mermaid
stateDiagram-v2
    [*] --> InitialLoading

    state "Loading (Initial Skeleton)" as InitialLoading
    state "Empty (No Items)" as EmptyState
    state "Error (AppError)" as ErrorState
    state "Content (items, page, isRefreshing, pagination)" as Content {
        [*] --> PageIdle
        state "PaginationState.Idle" as PageIdle
        state "PaginationState.Loading" as PageLoading
        state "PaginationState.EndReached" as PageEndReached

        PageIdle --> PageLoading : LoadNextPage (when not refreshing)
        PageLoading --> PageIdle : Page N+1 items appended (page + 1)
        PageLoading --> PageEndReached : Page N+1 empty (end of list)
        PageLoading --> PageIdle : Page N+1 failed (emit UiEffect toast, retryable)
        PageLoading --> PageIdle : Refresh cancels pageJob (isRefreshing = true)
        PageIdle --> PageIdle : Refresh keeps Content mounted (isRefreshing true to false)
        PageEndReached --> PageIdle : Refresh returns fresh page 1 with more pages
        PageEndReached --> PageEndReached : Refresh failed (keeps items + EndReached, emits UiEffect)
    }

    InitialLoading --> Content : Page 1 non-empty (page = 1)
    InitialLoading --> EmptyState : Page 1 empty
    InitialLoading --> ErrorState : Page 1 failed

    ErrorState --> InitialLoading : Refresh / Retry (fixes blank-grid flash)
    EmptyState --> InitialLoading : Refresh or SelectTopic

    Content --> InitialLoading : SelectTopic in FeedContentState (cancels jobs, resets)
    Content --> EmptyState : Refresh returns empty list

    note right of Content
        Content stays mounted on pull-to-refresh and pagination.
        Preserves Compose LazyVerticalStaggeredGrid and SwiftUI ScrollView position.
        Cancelling pageJob on Refresh eliminates isLoading + isRefreshing deadlocks.
    end note
```

---

### 5.3 Hybrid Persistent-Shell Screens (5 Screens)

4. **`FeedState`** ([`feature/feed`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt)) — Wave 2:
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

5. **`PhotoDetailsState`** ([`feature/details`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt)) — Wave 3:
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

6. **`CollectionDetailState`** ([`feature/collections`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt)) — Wave 3 *(locked to Hybrid dual-stream with inline retryable header error banner/header parity on Android `CollectionDetailScreen` and Apple `CollectionDetailView`, keeping `CollectionPhotosState.Content` resilient when header fails; alias `CollectionHeaderState` and `CollectionPhotosState` in [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift))*:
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

#### Diagram 4 — Multi-Stream & Progressive Hydration Architecture (`PhotoDetailsState` vs. `CollectionDetailState`)
*Contrasting `PhotoDetailsState` (Frame-0 `NavigationPreviewCache` seeding into `Ready` plus always-live outer `isFavorite`) against `CollectionDetailState` (two concurrent `headerJob`/`photosJob` streams with isolated error states and no VM preview cache).*

```mermaid
flowchart TD
    subgraph sg_photo ["PhotoDetailsState (:feature-details) — Progressive Hydration + Orthogonal Stream"]
        PD_Shell["PhotoDetailsState (Persistent Outer Shell)\nisFavorite: Boolean\ncontent: PhotoDetailsContent"]
        PD_FavStream["favoritesRepository.observeIsFavorite(photoId)\nUpdates isFavorite directly on outer shell\n(Valid when photo is absent; avoids updateStateIf drop)"]
        PD_Cache["NavigationPreviewCache Hit\nSeeds Frame-0 Ready immediately on init"]

        subgraph sg_pd_content ["sealed interface PhotoDetailsContent"]
            PD_Load["Loading\n(Cold deep-link, no preview)"]
            PD_Err["Error (AppError)\n(Fatal load failure, no photo)"]
            PD_Ready["Ready (photo: Photo)\nMounted continuously from Frame 0"]
        end

        subgraph sg_pd_nested ["Independent Sub-States Inside Ready"]
            PD_Sync["DetailsSyncState\nIdle | Loading | Failed(AppError)\n(Full EXIF and offline fallback)"]
            PD_Stats["PhotoStatsState\nLoading | Loaded(PhotoStats) | Failed(AppError)\n(Isolated; never clobbers photo)"]
        end

        PD_UX["UX Invariants Preserved\nCompose: sharedElement, bottomSheetState, pinch-zoom\nApple: .navigationTransition(.zoom), .presentationDetents"]

        PD_FavStream -->|"always-live shell copy"| PD_Shell
        PD_Shell --> sg_pd_content
        PD_Cache -->|"Frame-0 seed"| PD_Ready
        PD_Ready --> PD_Sync
        PD_Ready --> PD_Stats
        PD_Ready -.-> PD_UX
    end

    subgraph sg_col ["CollectionDetailState (:feature-collections) — Dual Concurrent Streams"]
        CD_Shell["CollectionDetailState (Persistent Outer Shell)\nheader: CollectionHeaderState\nphotos: CollectionPhotosState\nisRefreshing: Boolean"]
        CD_Refresh["Refresh Intent\nCancels BOTH headerJob and photosJob\n(Fixes live uncancelled photosJob race)"]

        subgraph sg_cd_header ["sealed interface CollectionHeaderState (headerJob — No VM Preview Cache)"]
            CD_HLoad["Loading"]
            CD_HErr["Error (AppError)\nSkips getRelatedCollections()\nFixes iOS infinite skeleton + Android blank box"]
            CD_HLoaded["Loaded\ncollection: PhotoCollection\nrelated: List of PhotoCollection\nisLoadingRelated: Boolean"]
        end

        subgraph sg_cd_photos ["sealed interface CollectionPhotosState (photosJob — Concurrent)"]
            CD_PLoad["Loading | Empty | Error (AppError)"]
            CD_PContent["Content\nphotos: List of Photo\npage: Int\npagination: PaginationState"]
        end

        CD_Contrast["Why Hybrid Instead of Pure Top-Level Sealed\nAvoids 3x4 cross-product explosion across 2 concurrent jobs\nIsolates header failures from photo pagination failures"]

        CD_Refresh -->|"atomic job reset"| CD_Shell
        CD_Shell --> sg_cd_header
        CD_Shell --> sg_cd_photos
        sg_cd_header -.-> CD_Contrast
        sg_cd_photos -.-> CD_Contrast
    end

    classDef shell fill:#e3f2fd,stroke:#1565c0,stroke-width:2px,color:#0d47a1
    classDef ready fill:#e8f5e9,stroke:#2e7d32,stroke-width:2px,color:#1b5e20
    classDef invariant fill:#fff8e1,stroke:#ef6c00,stroke-width:1.5px,color:#e65100
    class PD_Shell,CD_Shell shell
    class PD_Ready,CD_HLoaded,CD_PContent ready
    class PD_UX,CD_Contrast invariant
```

7. **`UserProfileState`** ([`feature/profile`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt)) — Wave 4 *(concrete non-generic tab sub-states)*:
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

sealed interface ProfilePhotosTabState {
    data object Idle : ProfilePhotosTabState
    data object Loading : ProfilePhotosTabState
    data object Empty : ProfilePhotosTabState
    data class Error(val error: AppError) : ProfilePhotosTabState
    data class Loaded(
        val photos: List<Photo>,
        val page: Int = 1,
        val pagination: PaginationState = PaginationState.Idle,
    ) : ProfilePhotosTabState
}

sealed interface ProfileCollectionsTabState {
    data object Idle : ProfileCollectionsTabState
    data object Loading : ProfileCollectionsTabState
    data object Empty : ProfileCollectionsTabState
    data class Error(val error: AppError) : ProfileCollectionsTabState
    data class Loaded(
        val collections: List<PhotoCollection>,
        val page: Int = 1,
        val pagination: PaginationState = PaginationState.Idle,
    ) : ProfileCollectionsTabState
}

sealed interface ProfileInsightsState {
    data object Idle : ProfileInsightsState
    data object Loading : ProfileInsightsState
    data class Loaded(val stats: UserStats) : ProfileInsightsState
    data class Error(val error: AppError) : ProfileInsightsState
}
```

8. **`UnifiedSearchState` / `typealias SearchState` + Non-Nullable `SearchFilters`** ([`feature/search`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt)) — Wave 4 *(concrete non-generic tab sub-states + non-nullable `enum class` filter models eliminating the final 2 nested nullables in `SearchFilters` and 2 nullable parameters in [`UnifiedSearchIntent.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchIntent.kt))*:
```kotlin
enum class SearchColorFilter(val apiValue: String) {
    ANY(""),
    BLACK_AND_WHITE("black_and_white"),
    BLACK("black"),
    WHITE("white"),
    YELLOW("yellow"),
    ORANGE("orange"),
    RED("red"),
    PURPLE("purple"),
    MAGENTA("magenta"),
    GREEN("green"),
    TEAL("teal"),
    BLUE("blue"),
}

enum class SearchOrientationFilter(val apiValue: String) {
    ANY(""),
    LANDSCAPE("landscape"),
    PORTRAIT("portrait"),
}

// Optional low-cost bonus eliminating raw "relevant"/"latest" string toggles
enum class SearchOrderBy(val apiValue: String) {
    RELEVANT("relevant"),
    LATEST("latest"),
}

data class SearchFilters(
    val orderBy: SearchOrderBy = SearchOrderBy.RELEVANT,
    val color: SearchColorFilter = SearchColorFilter.ANY,
    val orientation: SearchOrientationFilter = SearchOrientationFilter.ANY,
    val contentFilter: String = "low",
) {
    // Required because Kotlin 2.5.0 Swift Export does not bridge Kotlin default arguments
    constructor() : this(
        orderBy = SearchOrderBy.RELEVANT,
        color = SearchColorFilter.ANY,
        orientation = SearchOrientationFilter.ANY,
        contentFilter = "low",
    )
}

data class UnifiedSearchState(
    val query: String = "",
    val isSearchActive: Boolean = false,
    val activeTab: SearchTab = SearchTab.PHOTOS,
    val filters: SearchFilters = SearchFilters(),
    val searchHistory: List<String> = emptyList(),
    val photos: PhotoSearchTabState = PhotoSearchTabState.Idle,
    val collections: CollectionSearchTabState = CollectionSearchTabState.Idle,
    val users: UserSearchTabState = UserSearchTabState.Idle,
) : UiState

sealed interface PhotoSearchTabState {
    data object Idle : PhotoSearchTabState
    data object Loading : PhotoSearchTabState
    data object Empty : PhotoSearchTabState
    data class Error(val error: AppError) : PhotoSearchTabState
    data class Content(
        val photos: List<Photo>,
        val page: Int = 1,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : PhotoSearchTabState
}

sealed interface CollectionSearchTabState {
    data object Idle : CollectionSearchTabState
    data object Loading : CollectionSearchTabState
    data object Empty : CollectionSearchTabState
    data class Error(val error: AppError) : CollectionSearchTabState
    data class Content(
        val collections: List<CollectionSummary>,
        val page: Int = 1,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : CollectionSearchTabState
}

sealed interface UserSearchTabState {
    data object Idle : UserSearchTabState
    data object Loading : UserSearchTabState
    data object Empty : UserSearchTabState
    data class Error(val error: AppError) : UserSearchTabState
    data class Content(
        val users: List<User>,
        val page: Int = 1,
        val isRefreshing: Boolean = false,
        val pagination: PaginationState = PaginationState.Idle,
    ) : UserSearchTabState
}
```
* **`SearchFilters` Design & Boundary Invariants**:
  * **Exact UI & Localization Parity**: `SearchColorFilter` mirrors the exact 11 API colors + `ANY("")` shared by Android [`SearchHeader.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt) (`SearchColorDial`), [`SearchFiltersSheet.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt), and Apple [`SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift). `SearchOrientationFilter` exposes exactly 3 values (`ANY("")`, `LANDSCAPE("landscape")`, `PORTRAIT("portrait")`) matching existing Android and Apple UI strings without inventing untranslated `squarish` strings.
  * **Why `enum class` Beats `sealed interface` in Swift Export**: Placing these `enum class` types in `com.example.imagefeed.presentation.search` (`:feature-search`'s `rootPackage`, requiring zero `KotlinExportAliases.swift` entries) exports them as native Swift `enum`s with `CaseIterable` (`allCases`), `Equatable`, and `Hashable` — enabling `ForEach(SearchColorFilter.allCases, id: \.self)`, direct `switch`/`==` without `.sealedType()`/`.shared`, and `[SearchColorFilter: Color]` lookup maps (while Android's generic `ConnectedToggleGroup<T>` accepts enums natively).
  * **Intent & Repository Boundary**: Update `UnifiedSearchIntent.SelectColor(val color: SearchColorFilter)` and `SelectOrientation(val orientation: SearchOrientationFilter)` (removing 2 nullable intent parameters per `AGENTS.md` Invariant 3). Convert at the existing `SearchRepository` boundary inside [`UnifiedSearchViewModel.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModel.kt) (`color = filters.color.apiValue.ifEmpty { null }`, `orientation = filters.orientation.apiValue.ifEmpty { null }`), keeping `SearchRepository`, `SearchApiClient`, their tests, and `:core-agent`/`SearchAgentHandlers` 100% untouched.

#### Diagram 5 — Multi-Tab Persistent Shell Architecture & Swift Export Interop Rules
*`UnifiedSearchState` (persistent chrome shell with non-nullable `SearchFilters` enums) and `UserProfileState` (top-level sealed profile gate) using concrete non-generic per-tab sealed interfaces to avoid Kotlin 2.5.0 Swift Export generic erasure.*

```mermaid
flowchart TD
    subgraph sg_search ["UnifiedSearchState / SearchState (:feature-search) — Persistent Chrome Shell"]
        US_Shell["UnifiedSearchState (Persistent Outer Shell)\nquery: String | isSearchActive: Boolean | activeTab: SearchTab\nfilters: SearchFilters (SearchColorFilter, SearchOrientationFilter, SearchOrderBy)\nsearchHistory: List of String"]
        US_Guard["Protected Platform Chrome\nAndroid: SearchBar IME focus, NavigationBackHandler, SearchScreenInsetsTest .copy()\nApple: .searchable, @Namespace searchTabNamespace, native enum FilterSheet"]

        subgraph sg_us_tabs ["3 Independent Concrete Non-Generic Tab Sub-States"]
            US_Photos["photos: PhotoSearchTabState\nIdle | Loading | Empty | Error(AppError)\nContent(photos: List of Photo, page, isRefreshing, pagination)"]
            US_Cols["collections: CollectionSearchTabState\nIdle | Loading | Empty | Error(AppError)\nContent(collections: List of CollectionSummary, page, isRefreshing, pagination)"]
            US_Users["users: UserSearchTabState\nIdle | Loading | Empty | Error(AppError)\nContent(users: List of User, page, isRefreshing, pagination)"]
        end

        US_Fix["Fixes setTab() Full-Wipe Bug + Eliminates Final 2 Nullables\nPreserves 20-item tab retention + isolated PaginationState and errors\nConverts ANY (empty apiValue) to null at SearchRepository boundary only"]

        US_Shell -.-> US_Guard
        US_Shell --> US_Photos
        US_Shell --> US_Cols
        US_Shell --> US_Users
        sg_us_tabs -.-> US_Fix
    end

    subgraph sg_profile ["UserProfileState (:feature-profile) — Sealed Profile Gate + Tab Sub-States"]
        UP_Gate["sealed interface UserProfileState\n(Profile Gate — tabs cannot exist before user loads)"]
        UP_Load["Loading"]
        UP_Err["Error (AppError)"]
        UP_Content["Content (Persistent Profile Shell)\nuser: User | activeTab: ProfileTab | isRefreshing: Boolean\nTab updates via updateStateIf; cancels contentJob + statsJob on tab/refresh"]

        subgraph sg_up_tabs ["4 Concrete Non-Generic Per-Tab Sub-States Inside Content"]
            UP_Port["portfolio: ProfilePhotosTabState\nIdle | Loading | Empty | Error(AppError)\nLoaded(photos: List of Photo, page, pagination)"]
            UP_Likes["likes: ProfilePhotosTabState\n(Reuses concrete type for List of Photo)"]
            UP_Cols["collections: ProfileCollectionsTabState\nIdle | Loading | Empty | Error(AppError)\nLoaded(collections: List of PhotoCollection, page, pagination)"]
            UP_Stats["insights: ProfileInsightsState\nIdle | Loading | Loaded(UserStats) | Error(AppError)"]
        end

        UP_Fix["Fixes selectTab() isLoadingContent Deadlock and refresh() Job Race\nPreserves ProfileTabPicker @Namespace and per-tab caches"]

        UP_Gate --> UP_Load
        UP_Gate --> UP_Err
        UP_Gate --> UP_Content
        UP_Content --> UP_Port
        UP_Content --> UP_Likes
        UP_Content --> UP_Cols
        UP_Content --> UP_Stats
        sg_up_tabs -.-> UP_Fix
    end

    subgraph sg_swiftexport ["Kotlin 2.5.0 Swift Export Rules (Concrete Sealed Interfaces + Native Enums)"]
        SE_Bad["PROHIBITED: Generic SearchTabState of T / ProfileTabListState of T\nSwift Export erases custom generic type parameters\nForces unsafe as? casts in Swift 6 strict concurrency"]
        SE_Good["REQUIRED: Concrete Non-Generic Sealed Interfaces + Native Filter Enums\nExports strongly-typed arrays in Swift .sealedType() switches\nSearchColorFilter / SearchOrientationFilter export as CaseIterable, Hashable Swift enums"]
        SE_Bad -.->|"replaced by"| SE_Good
    end

    sg_us_tabs --> SE_Good
    sg_up_tabs --> SE_Good
    US_Shell --> SE_Good

    classDef shell fill:#e3f2fd,stroke:#1565c0,stroke-width:2px,color:#0d47a1
    classDef warn fill:#fdecea,stroke:#c62828,stroke-width:2px,color:#7f1d1d
    classDef ok fill:#e8f5e9,stroke:#2e7d32,stroke-width:2px,color:#1b5e20
    class US_Shell,UP_Content shell
    class SE_Bad warn
    class SE_Good,US_Fix,UP_Fix ok
```

---

### 5.4 Android Compose `stabilityConfigurationFiles` Design (Wave 5)

Because `:core-model` and `:feature-*` stay free of Compose runtime annotations, the Android Compose compiler treats all `List<T>`-bearing models and `UiState` hierarchies as Unstable by default. Once Wave 4 freezes all 8 sealed `UiState` and sub-state FQNs, Wave 5 wires a single shared Compose stability configuration cleanly via `build-logic`:

* **Kotlin 2.5.0 Compose Compiler Plugin DSL**: Uses `ComposeCompilerGradlePluginExtension.stabilityConfigurationFiles: ListProperty<RegularFile>` (the plural `ListProperty` is the **only** supported API in Kotlin 2.5.0; singular `stabilityConfigurationFile` is removed), plus opt-in `reportsDestination` / `metricsDestination` gated behind `-PcomposeCompilerReports=true`.
* **Single-Point `build-logic` Wiring**:
  * Shared file location: `config/compose/stability.conf` (mirroring `config/detekt/detekt.yml`).
  * `libs.kotlin.compose.gradlePlugin` is already `compileOnly` in [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts).
  * Add an internal `Project.configureComposeStability()` helper using `pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose")` to register `isolated.rootProject.projectDirectory.file("config/compose/stability.conf")` on `stabilityConfigurationFiles` (and opt-in reports on `-PcomposeCompilerReports=true`).
  * Invoke `configureComposeStability()` from both [`AndroidApplicationConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt) (`:androidApp`) and [`AndroidComposeLibraryConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt) (`:android-core-ui`, `:android-feature-details`). Using `withPlugin` keeps [`ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt)'s non-Compose `:androidApp` fixture green while ensuring zero per-module `build.gradle.kts` duplication and full Gradle Isolated Projects + configuration-cache compatibility.
* **Strict Safety Rules for `config/compose/stability.conf`**:

| Classification | Rules & Exact Entries | Why |
| :--- | :--- | :--- |
| **SAFE (Include)** | `com.example.imagefeed.model.*` (**single wildcard ONLY**); `com.example.imagefeed.model.AppError.*`; `com.example.imagefeed.model.color.*`; `com.example.imagefeed.details.model.*`; `com.example.imagefeed.profile.model.*`; `com.example.imagefeed.presentation.mvi.PaginationState` & `PaginationState.*`; explicit FQN list of all 8 finalized `UiState` types, their sealed sub-states (`FeedContentState*`, `TopicsState*`, `PhotoDetailsContent*`, `DetailsSyncState*`, `PhotoStatsState*`, `CollectionHeaderState*`, `CollectionPhotosState*`, `ProfilePhotosTabState*`, `ProfileCollectionsTabState*`, `ProfileInsightsState*`, `PhotoSearchTabState*`, `CollectionSearchTabState*`, `UserSearchTabState*`), `SearchFilters`, and filter/tab enums | 100% immutable `val`-only snapshot data classes, sealed hierarchies, and enums whose `List<T>` properties are never mutated in place — unlocks structural `.equals()` skippability for screen/section composables. |
| **STRICTLY PROHIBITED (Never Add)** | **NEVER `com.example.imagefeed.model.**`** | `com.example.imagefeed.model.cache.NavigationPreviewCache` (and `CacheLock`) lives under `model.cache` and holds mutable `LinkedHashMap` state. |
| **STRICTLY PROHIBITED (Never Add)** | **NEVER `com.example.imagefeed.presentation.**`** | Every `presentation.<feature>` package contains its mutable `*ViewModel` (`private var pageJob: Job?`, etc.). |
| **STRICTLY PROHIBITED (Never Add)** | **NEVER `kotlin.collections.List` (or `kotlin.collections.*`)** | Compose UI code holds `MutableList`/`ArrayList` instances (`Navigator.kt` `MutableList<NavKey>`, `UserInsightsView.kt` / `StatisticsChart.kt` `ArrayList<Offset>`). Globally marking `List` stable silently skips recomposition on in-place mutation; leaf composables taking bare `List<T>` safely continue using Strong Skipping's `===` check. |

### 5.5 Exact Cross-Platform Blast Radius Table

Total platform surface across all waves: **14 Android feature files** (+ 4 `build-logic`/`config/compose/stability.conf` files + `ConventionPluginsTest.kt` in Wave 5) + **13 Apple files** (10 wrapper/alias/test/fixture files + 3 targeted view files: `CollectionsFeedView.swift`, `CollectionDetailView.swift`, and `SearchView.swift` for `SearchFiltersSheetView`, shared 1:1 across `iosApp` and `macosApp`). [`MviObservation.swift`](../../iosApp/iosApp/Features/Common/MviObservation.swift) requires **0 edits**.

| Feature / Wave Target | Shared Kotlin Files (State + VM + `commonTest`) | Android Consumers (14 feature files + Wave 5 `build-logic`) | Apple Consumers (`iosApp` + `macosApp` — 13 files total) |
| :--- | :--- | :--- | :--- |
| **`FavoritesState`** | [`FavoritesState.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt), [`FavoritesViewModel.kt`](../../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModel.kt), [`FavoritesViewModelTest.kt`](../../feature/favorites/src/commonTest/kotlin/com/example/imagefeed/presentation/favorites/FavoritesViewModelTest.kt) | [`FavoritesScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/favorites/FavoritesScreen.kt), [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt) | [`FavoritesViewModel.swift`](../../iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift) |
| **`RandomPhotoState`** | [`RandomPhotoState.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt), [`RandomPhotoViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModel.kt), [`RandomPhotoViewModelTest.kt`](../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/random/RandomPhotoViewModelTest.kt) | [`MainActivity.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt) | [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift), [`FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift), [`PlatformNavigationShellTests.swift`](../../iosApp/iosAppTests/PlatformNavigationShellTests.swift) |
| **`CollectionsFeedState`** | [`CollectionsFeedState.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt), [`CollectionsFeedViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModel.kt), [`CollectionsFeedViewModelTest.kt`](../../feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedViewModelTest.kt) | [`CollectionsFeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt), [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt) | [`CollectionsFeedViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift), [`CollectionsFeedView.swift`](../../iosApp/iosApp/Features/Collections/CollectionsFeedView.swift) *(targeted retry fix)* |
| **`FeedState`** | [`FeedState.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt), [`FeedViewModel.kt`](../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedViewModel.kt), [`FeedViewModelTest.kt`](../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/feed/FeedViewModelTest.kt) | [`FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt), [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt) | [`FeedViewModel.swift`](../../iosApp/iosApp/Features/Feed/FeedViewModel.swift) |
| **`PhotoDetailsState`** | [`PhotoDetailsState.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt), [`PhotoDetailsViewModel.kt`](../../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt), [`PhotoDetailsViewModelTest.kt`](../../feature/details/src/commonTest/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModelTest.kt) | [`PhotoDetailsScreen.kt`](../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsScreen.kt), [`DetailsPreviewFixtures.kt`](../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/DetailsPreviewFixtures.kt), [`PhotoDetailsImmersiveTest.kt`](../../android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt) | [`PhotoDetailsViewModel.swift`](../../iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift) |
| **`CollectionDetailState`** | [`CollectionDetailState.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt), [`CollectionDetailViewModel.kt`](../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModel.kt), [`CollectionDetailViewModelTest.kt`](../../feature/collections/src/commonTest/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailViewModelTest.kt) | [`CollectionDetailScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt) *(inline retryable header error)*, [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt) | [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift), [`CollectionDetailViewModel.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift), [`CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift) *(inline retryable header error)* |
| **`UserProfileState`** | [`UserProfileState.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt), [`UserProfileViewModel.kt`](../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModel.kt), [`UserProfileViewModelTest.kt`](../../feature/profile/src/commonTest/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModelTest.kt) | [`UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt), [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt) | [`UserProfileViewModel.swift`](../../iosApp/iosApp/Features/Profile/UserProfileViewModel.swift) |
| **`UnifiedSearchState`** (`SearchState`) **+ `SearchFilters` Enums** | [`SearchState.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt), [`UnifiedSearchIntent.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchIntent.kt), [`UnifiedSearchViewModel.kt`](../../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModel.kt), [`UnifiedSearchViewModelTest.kt`](../../feature/search/src/commonTest/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModelTest.kt) | [`SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt), [`SearchHeader.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt), [`SearchFiltersSheet.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt), [`FeaturePreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt), [`SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt) | [`SearchViewModel.swift`](../../iosApp/iosApp/Features/Search/SearchViewModel.swift), [`SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift) *(`SearchFiltersSheetView` + optional tab-bar dedup)*, [`UIPreviewFixtures.swift`](../../iosApp/iosApp/Preview/UIPreviewFixtures.swift), [`PlatformNavigationShellTests.swift`](../../iosApp/iosAppTests/PlatformNavigationShellTests.swift) |
| **Compose Stability (Wave 5)** | None *(zero Kotlin state/VM edits)* | `config/compose/stability.conf` (new), `ComposeStabilityConfig.kt` (new helper in `build-logic`), [`AndroidApplicationConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt), [`AndroidComposeLibraryConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt), [`ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) | None *(zero Apple blast radius)* |

---

## 6. Wave-by-Wave Migration Plan & Mandatory Transitive Documentation Sync

### Living-Doc Anti-Bloat & Ownership Policy
Per [`AGENTS.md`](../../AGENTS.md) Invariant 3 (Living Code & Skill Anti-Bloat Policy) and [`wiki/README.md`](../../wiki/README.md):
* **[`AGENTS.md`](../../AGENTS.md)**: **0 edits across all waves** (stays `< 75` lines; Invariants 1 & 3 already govern MVI, Non-Nullable APIs, and skill anti-bloat).
* **[`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)**: Sole owner of the **Transitive Migration Status Table** (`0/8` → `2/8` → `4/8` → `6/8` → `8/8`) so any engineer or agent working mid-migration always sees exact living truth; deleted cleanly at Finalization.
* **[`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md) & [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md)**: Strictly concise imperative rules pointing to `wiki/architecture-and-modules.md` — zero per-screen checklists, file inventories, or multi-line templates.
* **[`wiki/business-rules.md`](../../wiki/business-rules.md) & [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md)**: Updated in the exact wave where referenced state symbols (`hasReachedEnd`, `PhotoDetailsState.photo`, `UnifiedSearchViewModel.setTab`) change so zero stale symbols ever sit on `main`.

#### Diagram 6 — Sequential Wave Roadmap & Paired Doc-Sync Pipeline
*Linear 7-spec sequential chain (Waves 0 → 1 → 2 → 3 → 4 → 5 → 6) where every spec declares explicit `Depends On` its immediate predecessor, pairing every code milestone with its exact transitive architecture state and living-documentation sync.*

```mermaid
flowchart TD
    subgraph sg_w0 ["Wave 0 — Core MVI Foundation (:core-mvi) | Depends On: None"]
        W0_Code["Code: Add PaginationState + updateStateIf via updateStateRaw\nGate: commonTest, Android build/lint, iosApp + macosApp"]
        W0_State["Transitive State: 0/8 Sealed (8/8 Flat)\nHelpers and non-generic Swift Export rules active"]
        W0_Doc["Paired Doc Sync\n- wiki/architecture-and-modules.md: add transitional tracker (0/8)\n- kmp-architecture + kmp-testing skills: concise sealed/updateStateIf rules\n- specs/steps.md: archive Wave 0 spec"]
        W0_Code --> W0_State
        W0_State -.-> W0_Doc
    end

    subgraph sg_w1 ["Wave 1 — Pure-Sealed Canaries (FavoritesState 3-Branch, RandomPhotoState) | Depends On: Wave 0"]
        W1_Code["Code: 2 pure sealed states (Favorites 3 branches + snackbar UiEffect), drop initialValue\nGate: commonTest, PlatformNavigationShellTests, iosApp + macosApp"]
        W1_State["Transitive State: 2/8 Sealed (2 Pure, 0 Hybrid, 6 Flat)\nEnd-to-end KMP to Swift Export to @Observable verified"]
        W1_Doc["Paired Doc Sync\n- wiki/architecture-and-modules.md: tracker 2/8 + pure-sealed exemplar\n- specs/steps.md: archive Wave 1 spec"]
        W1_Code --> W1_State
        W1_State -.-> W1_Doc
    end

    subgraph sg_w2 ["Wave 2 — Paginated Feeds (CollectionsFeedState, FeedState) | Depends On: Wave 1"]
        W2_Code["Code: Roll out PaginationState; fix refresh deadlocks and 3-way error clobber\nGate: commonTest, Android/iOS/macOS builds, ui-visual-review"]
        W2_State["Transitive State: 4/8 Sealed (3 Pure, 1 Hybrid, 4 Flat)\nPaginated feed state machine active across both feeds"]
        W2_Doc["Paired Doc Sync\n- wiki/architecture-and-modules.md: tracker 4/8 + hybrid/PaginationState exemplar\n- wiki/business-rules.md: update feed PaginationState wording; specs/steps.md"]
        W2_Code --> W2_State
        W2_State -.-> W2_Doc
    end

    subgraph sg_w3 ["Wave 3 — Detail & Multi-Stream (PhotoDetailsState, CollectionDetailState) | Depends On: Wave 2"]
        W3_Code["Code: Frame-0 Ready + persistent isFavorite; dual-stream CollectionDetail with inline retryable header error\nGate: PhotoDetailsImmersiveTest, iosApp + macosApp, ui-visual-review"]
        W3_State["Transitive State: 6/8 Sealed (3 Pure, 3 Hybrid, 2 Flat)\nProgressive hydration and inline header-error parity active"]
        W3_Doc["Paired Doc Sync\n- wiki/architecture-and-modules.md: tracker 6/8 + aliases note\n- wiki/performance-and-memory.md: Frame-0 Ready wording\n- wiki/business-rules.md: narrow legacy hasReachedEnd note; specs/steps.md"]
        W3_Code --> W3_State
        W3_State -.-> W3_Doc
    end

    subgraph sg_w4 ["Wave 4 — Complex Multi-Tab & SearchFilters Enums (UserProfile, UnifiedSearch) | Depends On: Wave 3"]
        W4_Code["Code: Backfill commonTest first; concrete per-tab sub-states; SearchFilters non-nullable enums\nGate: SearchScreenInsetsTest, Android/iOS/macOS builds & tests, ui-visual-review"]
        W4_State["Transitive State: 8/8 Sealed (3 Pure, 5 Hybrid, 0 Flat, 0/15 Nullables)\nAll 8 UiStates + SearchFilters migrated; FQNs frozen for Wave 5"]
        W4_Doc["Paired Doc Sync\n- wiki/business-rules.md: remove legacy hasReachedEnd + document 20-item retention & SearchFilters enums\n- wiki/architecture-and-modules.md: tracker 8/8 + native Swift filter enum note; specs/steps.md"]
        W4_Code --> W4_State
        W4_State -.-> W4_Doc
    end

    subgraph sg_w5 ["Wave 5 — Android Compose Stability Configuration (build-logic) | Depends On: Wave 4"]
        W5_Code["Code: Add config/compose/stability.conf + wire stabilityConfigurationFiles in build-logic\nGate: -PcomposeCompilerReports=true, ConventionPluginsTest, Isolated Projects"]
        W5_State["Transitive State: 8/8 Sealed + Stable Compose Models (3 Android Compose Modules)\nImmutable models/UiStates stable; model.cache, ViewModels, global List excluded"]
        W5_Doc["Paired Doc Sync\n- wiki/performance-and-memory.md: §3 stability.conf + safe-scope rules + reports flag\n- wiki/architecture-and-modules.md: §5 convention plugin stability wiring; specs/steps.md"]
        W5_Code --> W5_State
        W5_State -.-> W5_Doc
    end

    subgraph sg_final ["Wave 6 — Finalization & Archival (Zero Production Code) | Depends On: Wave 5"]
        F_Code["Full Verification: commonTest, Android unit/debug, ktlint, detekt,\niosApp + macosApp builds and XCTest suites, swift-export-audit, docs"]
        F_State["Final State: Selective/Hybrid Architecture (8/8) + Stable Compose Models\nZero transitional scaffolding or flat-state exceptions"]
        F_Doc["Final Doc Sync and Archival\n- wiki/architecture-and-modules.md: remove transitional tracker, write steady-state\n- kmp-architecture + kmp-testing skills: strip transitional qualifiers\n- wiki/adr-index.md: record ADR-16 + annotate ADR-04\n- wiki/issue-log.md + archive research in specs/researches/archive/ & specs/steps.md"]
        F_Code --> F_State
        F_State -.-> F_Doc
    end

    sg_w0 -->|"Depends On: Wave 0"| sg_w1
    sg_w1 -->|"Depends On: Wave 1"| sg_w2
    sg_w2 -->|"Depends On: Wave 2"| sg_w3
    sg_w3 -->|"Depends On: Wave 3"| sg_w4
    sg_w4 -->|"Depends On: Wave 4"| sg_w5
    sg_w5 -->|"Depends On: Wave 5"| sg_final

    classDef state fill:#e3f2fd,stroke:#1565c0,stroke-width:2px,color:#0d47a1
    classDef doc fill:#fff8e1,stroke:#ef6c00,stroke-width:1.5px,color:#e65100
    classDef done fill:#e8f5e9,stroke:#2e7d32,stroke-width:2px,color:#1b5e20
    class W0_State,W1_State,W2_State,W3_State,W4_State,W5_State state
    class W0_Doc,W1_Doc,W2_Doc,W3_Doc,W4_Doc,W5_Doc,F_Doc doc
    class F_State done
```

---

### Wave 0 — `:core-mvi` Foundation & Interop Guardrails
* **Depends On:** None.
* **Objective, Scope & Ownership**: Establish shared sealed-state primitives in `:core-mvi` and document non-generic Swift Export + MVI rules before touching any feature module. Owns `core/mvi/**`, `wiki/architecture-and-modules.md`, `.agents/skills/kmp-architecture/SKILL.md`, `.agents/skills/kmp-testing/SKILL.md`.
* **Code & Test Changes**:
  * Add `PaginationState` (`Idle | Loading | EndReached`) in `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/PaginationState.kt`.
  * Add `@PublishedApi internal fun updateStateRaw(transform: (S) -> S)` and `protected inline fun <reified T : S> updateStateIf(crossinline transform: (T) -> S)` to [`MviViewModel.kt`](../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt) (zero breaking changes; no nullable `currentStateAs<T>()`).
  * Append 2–3 unit tests to [`MviViewModelTest.kt`](../../core/mvi/src/commonTest/kotlin/com/example/imagefeed/presentation/mvi/MviViewModelTest.kt) verifying sealed transitions and `updateStateIf` on matching vs. non-matching branches.
* **Transitive Architecture State (`0/8` sealed; `8/8` flat)**:
  * `:core-mvi` exports `PaginationState` (under `CoreMvi`) and `updateStateIf<T>`, while all 8 production `UiState` classes remain flat `data class`es.
* **Transitive Documentation & Skill Updates**:
  1. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`## 3. Shared MVI / UDF & Coroutine Lifecycle` & `## 4. Apple Swift Interop Invariants`):
     * Document `PaginationState` and `updateStateIf<reified T : S>` (including the orthogonal-stream warning and non-nullable prohibition).
     * Fix minor existing doc drift: note [`MviObservation.swift`](../../iosApp/iosApp/Features/Common/MviObservation.swift) owns `stateTask`/`effectsTask` and `setIfChanged`.
     * Add temporary subsection `### UiState Sealed Migration Status (Transitive — 0/8 Complete)` with an 8-row table (`State | Module | Target Pattern | Current Status` — all 8 `Flat (Pending Wave 1–4)`) and active mid-migration rule forbidding generic sealed sub-states and redundant Android `initialValue`.
     * Add 1 bullet in `## 4` codifying Kotlin 2.5.0 Swift Export's concrete non-generic `sealed interface` rule, `KotlinExportAliases.swift`, and granular `@Observable` unpacking.
  2. [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md) (`## 1`, `## 2`, `## 4`): Add concise imperative bullets (zero inventories/templates): concrete non-generic `sealed interface` + `data object`/`data class`; `updateStateIf<T>` only for gated updates (never orthogonal streams; no nullable `currentStateAs`); omit redundant `initialValue` on Android `collectAsStateWithLifecycle()` and unpack `.sealedType()` via `setIfChanged` on Apple; consult `wiki/architecture-and-modules.md` for transitional per-screen status.
  3. [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md) (`## 2` / `## 3`): Add 1 concise bullet requiring branch assertions (`assertIs<...>` / exhaustive `when`) on migrated screens and `updateStateIf` branch-guard coverage, pointing to `wiki/architecture-and-modules.md` for migrated vs. flat status.
  4. [`specs/steps.md`](../../specs/steps.md): Append 1-line archive row for Wave 0 spec.
* **Verification Gate**: `./gradlew :core-mvi:allTests :androidApp:assembleDebug ktlintCheck detekt detektMetadataCommonMain` + Swift Export build verification on BOTH `iosApp` and `macosApp` (including `iosAppTests`/`macosAppTests`) + `./scripts/verify.sh docs`.

---

### Wave 1 — Pure-Sealed Canaries (`FavoritesState` + `RandomPhotoState`)
* **Depends On:** Wave 0.
* **Objective, Scope & Ownership**: Prove `:core-mvi`, Android Compose without `initialValue`, Kotlin 2.5.0 Swift Export `.sealedType()`, `KotlinExportAliases.swift`, and `PlatformNavigationShellTests.swift` end-to-end on the two lowest-risk screens. Owns `:feature-favorites`, `feature/feed/.../random/**`, `FavoritesScreen.kt`, `MainActivity.kt` (random-photo slices), `FavoritesViewModel.swift`, `FeedViewModel.swift` (`observeRandomPhotoState` slice), `KotlinExportAliases.swift` (random alias verification), `PlatformNavigationShellTests.swift` (random tests).
* **Code & Test Changes + Bugs Resolved**:
  * Migrate `FavoritesState` to strictly **3 branches** (`Loading | Empty | Content(photos)`), preserving the existing Room read-error snackbar `UiEffect`, and migrate `RandomPhotoState` (`Idle | Loading | Loaded(photo) | Error(error)`).
  * **Bug #2 Fixed**: Collapse `RandomPhotoViewModel`'s torn 2-step empty emission into atomic `if (photo != null) Loaded(photo) else Error(AppError.NotFound)` and eliminate stale `photo` + `error` combinations.
  * Drop redundant `initialValue` on `FavoritesScreen.kt`, update `MainActivity.kt` (L296/374/442/456), `FeaturePreviewFixtures.kt`, `FavoritesViewModel.swift`, `FeedViewModel.swift`, and `PlatformNavigationShellTests.swift` (L158–200).
* **Transitive Architecture State (`2/8` sealed; `6/8` flat)**:
  * **Sealed (2 Pure)**: `FavoritesState`, `RandomPhotoState`.
  * **Flat (6 Pending)**: `CollectionsFeedState`, `FeedState`, `PhotoDetailsState`, `CollectionDetailState`, `UserProfileState`, `UnifiedSearchState`.
  * End-to-end Kotlin → Swift Export `.sealedType()` → `@Observable` `setIfChanged` path is proven in production; `PaginationState` remains ready for Wave 2.
* **Transitive Documentation & Skill Updates**:
  1. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`### UiState Sealed Migration Status (Transitive — 2/8 Complete)`): Flip `FavoritesState` and `RandomPhotoState` rows to `Sealed (Pure — Wave 1)` with canonical links; keep the remaining 6 `Flat (Pending Wave 2–4)`.
  2. Skills (`.agents/skills/kmp-architecture/SKILL.md`, `kmp-testing/SKILL.md`): **No edits** unless Wave 1 reveals an empirical Swift Export or test-harness gotcha (anti-bloat rule).
  3. [`specs/steps.md`](../../specs/steps.md): Append 1-line row for Wave 1 spec (and log any systemic friction in [`wiki/issue-log.md`](../../wiki/issue-log.md) if discovered).
* **Verification Gate**: `./gradlew :feature-favorites:allTests :feature-feed:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` + BOTH `iosApp` and `macosApp` builds + `iosAppTests`/`macosAppTests` (`PlatformNavigationShellTests.swift`) + `./scripts/verify.sh docs`.

---

### Wave 2 — Paginated Feeds (`CollectionsFeedState` + `FeedState`)
* **Depends On:** Wave 1.
* **Objective, Scope & Ownership**: Roll out `PaginationState` across both paginated feeds, prove the first Hybrid shell+sub-state screen (`FeedState`), and eliminate refresh/topic deadlocks. Owns `feature/feed/.../feed/**`, `feature/collections/.../collections/**`, `FeedScreen.kt`, `CollectionsFeedScreen.kt`, `FeaturePreviewFixtures.kt` (feed/collections slices), `FeedViewModel.swift` (`applyState` slice), `CollectionsFeedViewModel.swift`, `CollectionsFeedView.swift` (targeted retry fix).
* **Code & Test Changes + Bugs Resolved**:
  * Migrate `CollectionsFeedState` (Pure Sealed + `PaginationState`) and `FeedState` (Hybrid: `selectedTopicSlug` + `TopicsState` + `FeedContentState` with `PaginationState`).
  * **Bugs #1 & #3 Fixed**: `Refresh` from `Error`/`Empty` transitions to `Loading` (eliminating retry-from-error empty-grid flash); `Refresh` from `Content` cancels `pageJob`, sets `isRefreshing = true`, resets `pagination` if `Loading`, and keeps `Content` mounted (preserving scroll position and preventing `isLoading`+`isRefreshing` deadlocks); `selectTopic()` cancels refresh/page jobs; `TopicsState.Error` no longer triggers full-screen photo `ErrorView`; remove `state.error!!` in `CollectionsFeedScreen.kt:221`.
  * Drop redundant `initialValue` on `FeedScreen.kt` and `CollectionsFeedScreen.kt`; hoist narrow `(topics, selectedTopicSlug)` slice in Compose; add regression tests for mid-refresh topic switch, failed refresh retry, and retry-from-error.
* **Transitive Architecture State (`4/8` sealed; `4/8` flat)**:
  * **Sealed (3 Pure + 1 Hybrid)**: `FavoritesState`, `RandomPhotoState`, `CollectionsFeedState`, `FeedState`.
  * **Flat (4 Pending)**: `PhotoDetailsState`, `CollectionDetailState`, `UserProfileState`, `UnifiedSearchState`.
  * `PaginationState` is now live in production across both primary feeds.
* **Transitive Documentation & Skill Updates**:
  1. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`### UiState Sealed Migration Status (Transitive — 4/8 Complete)`): Flip `CollectionsFeedState` (`Sealed — Pure + PaginationState`) and `FeedState` (`Sealed — Hybrid`) rows; add 1-line guidance citing `FeedState` as the Hybrid exemplar and noting `isRefreshing` + `pagination` stay inside `Content`.
  2. [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3. Feed, Topic Curation & Pagination Rules`): Replace stale `hasReachedEnd = true` / `isLoading || isRefreshing || hasReachedEnd` wording for `FeedState` & `CollectionsFeedState` with `PaginationState.EndReached` / `Content.isRefreshing`, explicitly noting `CollectionDetailState`, `UserProfileState`, and `UnifiedSearchState` still use legacy `hasReachedEnd` until Waves 3–4.
  3. [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md): Verify its existing 1-line `FeedViewModelTest.kt` exemplar link remains accurate (no boilerplate added).
  4. [`specs/steps.md`](../../specs/steps.md): Append 1-line row for Wave 2 spec.
* **Verification Gate**: `./gradlew :feature-feed:allTests :feature-collections:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` + BOTH `iosApp` and `macosApp` builds/tests + [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) (verifying retry-from-error and pull-to-refresh scroll preservation) + `./scripts/verify.sh docs`.

---

### Wave 3 — Detail & Multi-Stream Screens (`PhotoDetailsState` + `CollectionDetailState`)
* **Depends On:** Wave 2.
* **Objective, Scope & Ownership**: Model Frame-0 progressive hydration (`PhotoDetailsState`) and dual concurrent streams (`CollectionDetailState`) safely without breaking hero transitions, zoom, or detented sheets, and deliver inline retryable header-error UX parity on Android and Apple. Owns `:feature-details`, `feature/collections/.../collection/**`, `:android-feature-details` (`PhotoDetailsScreen.kt`, `DetailsPreviewFixtures.kt`, `PhotoDetailsImmersiveTest.kt`), `CollectionDetailScreen.kt`, `FeaturePreviewFixtures.kt` (collection-detail slice), `PhotoDetailsViewModel.swift`, `CollectionDetailViewModel.swift`, `CollectionDetailView.swift`, `KotlinExportAliases.swift`.
* **Code & Test Changes + Bugs Resolved**:
  * Migrate `PhotoDetailsState` (outer `isFavorite` + `PhotoDetailsContent` with `DetailsSyncState` & `PhotoStatsState`): preserve `NavigationPreviewCache` Frame-0 `Ready(photo, detailsSync = Loading, stats = Loading)` seeding, offline favorite fallback, and `toggleFavoriteRemovesAlreadySavedPhotoWhenPhotoIsNull` ([`PhotoDetailsViewModelTest.kt`](../../feature/details/src/commonTest/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModelTest.kt)).
  * Migrate `CollectionDetailState` (Hybrid dual-stream: outer `isRefreshing` + `CollectionHeaderState` + `CollectionPhotosState` using `PaginationState`).
  * **Bug #4 Fixed + Locked Header-Error Parity**: Cancel both `headerJob` and `photosJob` in `CollectionDetailViewModel.refresh()`; skip `getRelatedCollections()` when `getCollection()` fails; isolate header vs. photos errors; render an **inline retryable header error banner/header** on both Android ([`CollectionDetailScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionDetailScreen.kt), replacing the blank 300dp box) and Apple ([`CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift), replacing the infinite skeleton) while keeping `CollectionPhotosState.Content` visible and scrollable.
  * Register `CollectionHeaderState` and `CollectionPhotosState` in [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift); drop redundant `initialValue` on both Android screens; update `PhotoDetailsImmersiveTest.kt` (L369/429/561/581/619).
* **Transitive Architecture State (`6/8` sealed; `2/8` flat)**:
  * **Sealed (3 Pure + 3 Hybrid)**: `FavoritesState`, `RandomPhotoState`, `CollectionsFeedState`, `FeedState`, `PhotoDetailsState`, `CollectionDetailState`.
  * **Flat (2 Pending — Multi-Tab Only)**: `UserProfileState`, `UnifiedSearchState`.
* **Transitive Documentation & Skill Updates**:
  1. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`### UiState Sealed Migration Status (Transitive — 6/8 Complete)` & `## 4`): Flip `PhotoDetailsState` and `CollectionDetailState` to `Sealed (Hybrid — Wave 3)` leaving only the 2 multi-tab states pending Wave 4; add brief inline mention of `CollectionHeaderState`/`CollectionPhotosState` in `KotlinExportAliases.swift`.
  2. [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md) (`## 2. Network, Storage & DI Hygiene`): Update `"seeds PhotoDetailsState.photo synchronously on Frame 0"` → `"seeds PhotoDetailsState.content with PhotoDetailsContent.Ready(photo, detailsSync = Loading, stats = Loading) synchronously on Frame 0"`.
  3. [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3`): Narrow the legacy `hasReachedEnd` transitional qualifier to only `UserProfileState` and `UnifiedSearchState`.
  4. [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md): Update concisely if `CollectionDetail`'s inline retryable header error banner affects documented error/navigation behavior; otherwise zero edits.
  5. [`specs/steps.md`](../../specs/steps.md): Append 1-line row for Wave 3 spec.
* **Verification Gate**: `./gradlew :feature-details:allTests :feature-collections:allTests :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` + `PhotoDetailsImmersiveTest` + BOTH `iosApp` and `macosApp` builds/tests + [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) (verifying Frame-0 hero, zoom/sheet detents, and inline retryable CollectionDetail header-error parity) + `./scripts/verify.sh docs`.

---

### Wave 4 — Complex Multi-Tab Screens & `SearchFilters` Typed Enums (`UserProfileState` + `UnifiedSearchState`)
* **Depends On:** Wave 3.
* **Objective, Scope & Ownership**: Migrate the two largest multi-tab ViewModels using concrete non-generic per-tab sealed sub-states and replace `SearchFilters`'s nullable `String?` color/orientation fields with non-nullable Swift Export-friendly enums, backfilling sparse `commonTest` coverage **first** before refactoring reducers. Owns `:feature-profile`, `:feature-search` (including `UnifiedSearchIntent.kt`), `UserProfileScreen.kt`, `SearchScreen.kt`, `SearchHeader.kt`, `SearchFiltersSheet.kt`, `FeaturePreviewFixtures.kt` (profile/search slices), `SearchScreenInsetsTest.kt`, `UserProfileViewModel.swift`, `SearchViewModel.swift`, `SearchView.swift`, `UIPreviewFixtures.swift`, `PlatformNavigationShellTests.swift` (search slice).
* **Code & Test Changes + Bugs Resolved**:
  * **Test-First Prerequisite**: Expand [`UserProfileViewModelTest.kt`](../../feature/profile/src/commonTest/kotlin/com/example/imagefeed/presentation/profile/UserProfileViewModelTest.kt) (currently 5 tests) and [`UnifiedSearchViewModelTest.kt`](../../feature/search/src/commonTest/kotlin/com/example/imagefeed/presentation/search/UnifiedSearchViewModelTest.kt) (currently 9 tests) to cover pagination, refresh, tab switching, collections/users search, per-tab errors, and typed filter selection **before** altering reducer logic.
  * Migrate `UserProfileState` (top-level sealed gate + `ProfilePhotosTabState`, `ProfileCollectionsTabState`, `ProfileInsightsState`) and `UnifiedSearchState` (persistent chrome shell + `PhotoSearchTabState`, `CollectionSearchTabState`, `UserSearchTabState`).
  * **Non-Nullable `SearchFilters` Typed Modeling**: Introduce `SearchColorFilter`, `SearchOrientationFilter`, and optional `SearchOrderBy` (`enum class` with non-nullable `apiValue: String` + `ANY("")` sentinel, keeping secondary `constructor()` on `SearchFilters` for Swift Export). Update `UnifiedSearchIntent.SelectColor`/`SelectOrientation` to non-nullable enum parameters, convert `.apiValue.ifEmpty { null }` inside `UnifiedSearchViewModel` at the `SearchRepository` boundary (leaving `SearchRepository`, `SearchApiClient`, tests, and `:core-agent` untouched), and update Android (`SearchHeader.kt`, `SearchFiltersSheet.kt`, `SearchScreen.kt`) and Apple (`SearchViewModel.swift`, `SearchView.swift`, `UIPreviewFixtures.swift`) to consume the native Swift/Kotlin enums directly. Total `UiState` nullables drop from 15 (13 top-level + 2 nested) to **0**.
  * **Bugs #5 & #6 Fixed**: Cancel `contentJob`/`statsJob` on `UserProfileViewModel.selectTab()` and `refresh()` (fixing the `isLoadingContent` deadlock and stale-append race); replace `UnifiedSearchViewModel.setTab()`'s full-wipe `performSearch(..., reset = true)` with per-tab fetching and cancel prior tab jobs (restoring the 20-item tab retention rule and isolating per-tab `PaginationState` and errors).
  * Drop the final 2 redundant `initialValue` calls on Android; confirm [`SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt) `.copy()` calls remain clean on the persistent outer shell.
* **Transitive Architecture State (`8/8` sealed; `0/8` flat; `0/15` nullables — Sealed State FQNs Frozen for Wave 5)**:
  * **Sealed (All `8/8` — 3 Pure + 5 Hybrid)**: Every production `UiState` and `SearchFilters` enum is migrated; all 6 verified live bugs are resolved; zero redundant Android `initialValue` calls remain; all ~30 sealed sub-state FQNs are now frozen for Wave 5 Compose stability configuration.
* **Transitive Documentation & Skill Updates**:
  1. [`wiki/business-rules.md`](../../wiki/business-rules.md) (`## 3` & `## 4`): Remove the transitional `hasReachedEnd` qualifier from `## 3` (all paginated screens now use `PaginationState`); in `## 4. Unified Search & Filtering Rules`, confirm the 20-item inactive tab retention rule operates per-tab on `PhotoSearchTabState` / `CollectionSearchTabState` / `UserSearchTabState` without cross-tab wiping, and document `SearchFilters`'s non-nullable `SearchColorFilter` & `SearchOrientationFilter` (and `SearchOrderBy`) enums mapping `ANY("")` to omitted API query params at the repository boundary.
  2. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`### UiState Sealed Migration Status (Transitive — 8/8 Complete)` & `## 4`): Mark `8/8 Complete` and note native Swift `enum` (`CaseIterable`, `Equatable`, `Hashable`) export for `SearchFilters` enums under `## 4`.
  3. [`specs/steps.md`](../../specs/steps.md): Append 1-line row for Wave 4 spec.
* **Verification Gate**: `./gradlew :feature-profile:allTests :feature-search:allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` + `SearchScreenInsetsTest` + BOTH `iosApp` and `macosApp` builds/tests (`PlatformNavigationShellTests.swift`) + [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) (verifying `SearchColorDial` and `SearchFiltersSheet` / `SearchFiltersSheetView` parity) + `./scripts/verify.sh docs`.

---

### Wave 5 — Android Compose `stabilityConfigurationFiles` (`build-logic` + `config/compose/stability.conf`)
* **Depends On:** Wave 4 *(requires finalized, frozen FQNs for all 8 sealed `UiState` types, sub-states, and `SearchFilters` enums)*.
* **Objective, Scope & Ownership**: Author `config/compose/stability.conf` once against frozen FQNs and wire Kotlin 2.5.0's plural `stabilityConfigurationFiles` + opt-in `-PcomposeCompilerReports=true` reporting cleanly via `build-logic` across all 3 Android Compose modules (`:androidApp`, `:android-core-ui`, `:android-feature-details`), with zero Apple blast radius. Owns `config/compose/stability.conf`, `build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/**` (`ComposeStabilityConfig.kt`, `AndroidApplicationConventionPlugin.kt`, `AndroidComposeLibraryConventionPlugin.kt`), `build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt`, `wiki/performance-and-memory.md`, `wiki/architecture-and-modules.md`.
* **Code & Test Changes**:
  * Create `config/compose/stability.conf` containing strictly immutable snapshot types per Section 5.4 (`com.example.imagefeed.model.*` single wildcard only, `AppError.*`, `model.color.*`, `details.model.*`, `profile.model.*`, `PaginationState`/`PaginationState.*`, explicit finalized `UiState` + sealed sub-state FQNs, `SearchFilters`, and filter/tab enums — explicitly excluding `model.**`/`NavigationPreviewCache`, `presentation.**`/`*ViewModel`, and global `kotlin.collections.List`).
  * Add `Project.configureComposeStability()` using `pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose")` to configure `ComposeCompilerGradlePluginExtension.stabilityConfigurationFiles.add(isolated.rootProject.projectDirectory.file("config/compose/stability.conf"))` plus opt-in `reportsDestination`/`metricsDestination` when `-PcomposeCompilerReports=true`. Wire it from [`AndroidApplicationConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt) and [`AndroidComposeLibraryConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt).
  * Add Gradle TestKit verification in [`ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) confirming `stabilityConfigurationFiles` wiring, non-Compose fixture safety, and configuration-cache reuse.
* **Transitive Architecture State (`8/8` sealed + Android Compose stability configured — Code Complete, Pre-Finalization)**:
  * All 8 `UiState` types, their sealed sub-states, `SearchFilters`, and immutable `:core-model` types report `stable` in Compose compiler metrics across `:androidApp`, `:android-core-ui`, and `:android-feature-details`, while mutable caches, ViewModels, and bare `MutableList`/`List` collections remain safely excluded.
* **Transitive Documentation & Skill Updates**:
  1. [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md) (`## 3. Android Compose`): Document `config/compose/stability.conf` wired via `build-logic` across all 3 Android Compose modules, the safe-scope invariants (excluding `model.cache`, `*ViewModel`, and global `kotlin.collections.List`), and the opt-in `-PcomposeCompilerReports=true` verification flag.
  2. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`## 5. Build Infrastructure`): Note shared `config/compose/stability.conf` wiring in the `imagefeed.android.application` and `imagefeed.android.compose.library` convention plugin bullets.
  3. [`specs/steps.md`](../../specs/steps.md): Append 1-line row for Wave 5 spec.
* **Verification Gate**:
  * `./gradlew :androidApp:compileReleaseKotlin :android-core-ui:compileReleaseKotlin :android-feature-details:compileReleaseKotlin -PcomposeCompilerReports=true` — inspect `build/compose_compiler/*-classes.txt` and `*-composables.txt` to confirm every `UiState`/sub-state/model is `stable`, screen composables are `skippable`, and `NavigationPreviewCache` / `*ViewModel` are NOT marked stable.
  * `./gradlew -p build-logic :convention:test`
  * `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true`
  * `./gradlew :androidApp:testDebugUnitTest :android-core-ui:testDebugUnitTest :android-feature-details:testDebugUnitTest ktlintCheck detekt` + `./scripts/verify.sh docs`.

---

### Wave 6 — Finalization & Archival — Convergence to Final Architecture State
* **Depends On:** Wave 5 *(dedicated zero-production-code docs/skills/ADR/archival spec per [`research-lifecycle`](../../.agents/skills/research-lifecycle/SKILL.md) §4.3)*.
* **Objective, Scope & Ownership**: Remove all transitional migration scaffolding, record the permanent ADR, run the full cross-platform regression gate, and archive this parent research once all 6 implementation specs (Waves 0–5) reside in `specs/archive/`. Owns `wiki/architecture-and-modules.md`, `wiki/adr-index.md`, `wiki/issue-log.md`, `.agents/skills/kmp-architecture/SKILL.md`, `.agents/skills/kmp-testing/SKILL.md`, `specs/researches/uistate_sealed_class_migration.md`, `specs/steps.md`.
* **Final Architecture State (`8/8` Steady State + Stable Compose Models — Zero Transitional Scaffolding)**:
  * All 8 `UiState` hierarchies permanently follow **Selective / Hybrid Sealed Modeling** backed by `:core-mvi` `PaginationState` and `updateStateIf<T>`, non-nullable `SearchFilters` enums, concrete non-generic Kotlin 2.5.0 Swift Export `.sealedType()` bridges, granular Apple `@Observable` `setIfChanged` unpacking, zero default `initialValue` on Android `collectAsStateWithLifecycle()`, and `build-logic`-wired `config/compose/stability.conf` across all 3 Android Compose modules.
* **Final Documentation, ADR & Archival Updates**:
  1. [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md): **Delete** the temporary `### UiState Sealed Migration Status (Transitive — 8/8 Complete)` table and all `"pending"` / `"flat vs. sealed"` mid-migration prose. Replace with a single permanent paragraph under `## 3. Shared MVI / UDF & Coroutine Lifecycle` stating the steady-state Selective/Hybrid architecture.
  2. [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md) & [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md): Strip `"while transitional"` / `"migrated vs. flat"` qualifiers so both skills state the permanent invariants cleanly (keeping `kmp-architecture` ≤ ~45 lines and `kmp-testing` ≤ ~36 lines).
  3. [`wiki/adr-index.md`](../../wiki/adr-index.md):
     * Append **ADR-16**: *Adopt Selective/Hybrid Sealed `UiState` Modeling (Pure Top-Level Sealed for single-stream screens, Persistent Shell + Concrete Non-Generic `sealed interface` sub-states for multi-stream/multi-tab screens, shared `:core-mvi` `PaginationState` & `updateStateIf`, non-nullable `SearchFilters` enums, granular Apple `@Observable` unpacking, and `build-logic`-wired Android Compose `stabilityConfigurationFiles`)* — Status `Active`, referencing the archived child spec range.
     * Annotate **ADR-04** (`Standardize presentation on Shared MVI / UDF...`) with `*(evolved with Selective/Hybrid sealed UiState modeling per ADR-16)*`.
  4. [`wiki/issue-log.md`](../../wiki/issue-log.md): Close any resolved migration items; log new items only if execution uncovered genuine systemic friction.
  5. **Pre-Archive Independent Audit & Research Archival**: Run the read-only combined-diff audit (`research-lifecycle` §5.1), update this research to `**Status:** Completed`, shift repo-relative links one level deeper (`../../` → `../../../`), move to `specs/researches/archive/uistate_sealed_class_migration.md`, and append a row under `## Research Archive Index` in [`specs/steps.md`](../../specs/steps.md).
* **Full Final Verification Gate** (per [`verification-and-linting`](../../.agents/skills/verification-and-linting/SKILL.md)): `./scripts/verify.sh kotlin` + `./gradlew -p build-logic :convention:test :android-core-ui:testDebugUnitTest :android-core-ui:compileDebugAndroidTestKotlin :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt detektMetadataCommonMain` + `./scripts/verify.sh swift` (XcodeGen, SwiftFormat, strict SwiftLint, BOTH `iosApp` and `macosApp` builds & XCTest suites) + `./scripts/verify.sh swift-export-audit` + `./scripts/verify.sh docs`.

---

## 7. Child-Spec Decomposition (Sequential 7-Spec Chain)

> [!IMPORTANT]
> This research is **`Status: Decomposed`** into 7 collision-safe `Approved` child specs (`124`–`130`) verified against `main` (`max = 123`) and ready for sequential execution via [`spec-execute`](../../.agents/skills/spec-execute/SKILL.md).

All 7 child specs execute **strictly sequentially** in a single linear dependency chain (`124 → 125 → 126 → 127 → 128 → 129 → 130`), with **every spec explicitly declaring `Depends On`** pointing to its immediate predecessor:

| Wave | Child Spec | Depends On | Scope / File Ownership | Wiki & Skill Impact |
| :---: | :--- | :--- | :--- | :--- |
| **0** | [`124_mvi_sealed_state_foundation.md`](../archive/124_mvi_sealed_state_foundation.md) | `None` | `core/mvi/**` (`PaginationState`, `updateStateIf` / `updateStateRaw`, `MviViewModelTest`) | `wiki/architecture-and-modules.md` (add 0/8 tracker + MVI/Swift rules), `kmp-architecture/SKILL.md`, `kmp-testing/SKILL.md`, `specs/steps.md` |
| **1** | [`125_sealed_uistate_canaries_favorites_random.md`](../125_sealed_uistate_canaries_favorites_random.md) | `124` | `:feature-favorites` (3-branch `FavoritesState` + snackbar `UiEffect`), `feature/feed/.../random/**`, `FavoritesScreen.kt`, `MainActivity.kt` (random), `FeaturePreviewFixtures.kt`, `FavoritesViewModel.swift`, `FeedViewModel.swift` (random), `KotlinExportAliases.swift`, `PlatformNavigationShellTests.swift` (random) | `wiki/architecture-and-modules.md` (tracker → 2/8), `specs/steps.md` |
| **2** | [`126_sealed_uistate_paginated_feeds.md`](../archive/126_sealed_uistate_paginated_feeds.md) | `125` | `feature/feed/.../feed/**`, `feature/collections/.../collections/**`, `FeedScreen.kt`, `CollectionsFeedScreen.kt`, `FeaturePreviewFixtures.kt`, `FeedViewModel.swift` (`applyState`), `CollectionsFeedViewModel.swift`, `CollectionsFeedView.swift` | `wiki/architecture-and-modules.md` (tracker → 4/8), `wiki/business-rules.md` (§3), `specs/steps.md` |
| **3** | [`127_sealed_uistate_details_and_collection_detail.md`](../archive/127_sealed_uistate_details_and_collection_detail.md) | `126` | `:feature-details`, `feature/collections/.../collection/**`, `:android-feature-details` (`PhotoDetailsScreen.kt`, `DetailsPreviewFixtures.kt`, `PhotoDetailsImmersiveTest.kt`), `CollectionDetailScreen.kt` (inline retryable header error), `FeaturePreviewFixtures.kt`, `PhotoDetailsViewModel.swift`, `CollectionDetailViewModel.swift`, `CollectionDetailView.swift` (inline retryable header error), `KotlinExportAliases.swift` | `wiki/architecture-and-modules.md` (tracker → 6/8 + aliases), `wiki/performance-and-memory.md` (§2 Frame-0), `wiki/business-rules.md` (§3), `specs/steps.md` |
| **4** | [`128_sealed_uistate_multitab_and_search_filters.md`](../128_sealed_uistate_multitab_and_search_filters.md) | `127` | `:feature-profile`, `:feature-search` (`SearchState.kt`, `UnifiedSearchIntent.kt`, `UnifiedSearchViewModel.kt`, tests), `UserProfileScreen.kt`, `SearchScreen.kt`, `SearchHeader.kt`, `SearchFiltersSheet.kt`, `FeaturePreviewFixtures.kt`, `SearchScreenInsetsTest.kt`, `UserProfileViewModel.swift`, `SearchViewModel.swift`, `SearchView.swift`, `UIPreviewFixtures.swift`, `PlatformNavigationShellTests.swift` (search) | `wiki/architecture-and-modules.md` (tracker → 8/8 + native Swift enum note), `wiki/business-rules.md` (§3 & §4 retention + `SearchFilters` enums), `specs/steps.md` |
| **5** | [`129_android_compose_stability_configuration.md`](../129_android_compose_stability_configuration.md) | `128` | `config/compose/stability.conf` (new), `build-logic/convention/**` (`ComposeStabilityConfig.kt`, `AndroidApplicationConventionPlugin.kt`, `AndroidComposeLibraryConventionPlugin.kt`, `ConventionPluginsTest.kt`) — zero Apple files | `wiki/performance-and-memory.md` (§3 Compose stability + safe-scope rules + `-PcomposeCompilerReports=true`), `wiki/architecture-and-modules.md` (§5 Build Infrastructure), `specs/steps.md` |
| **6** *(Final)* | [`130_sealed_uistate_finalization_and_adr.md`](../130_sealed_uistate_finalization_and_adr.md) | `129` | Docs, skills, ADR, and research archival only (zero production code edits) | Remove transitional tracker in `wiki/architecture-and-modules.md`, finalize `kmp-architecture` & `kmp-testing` skills, add **ADR-16** & annotate **ADR-04** in `wiki/adr-index.md`, sync `wiki/issue-log.md`, archive research & update `specs/steps.md` |

*(Sequential execution completely avoids merge conflicts on shared files—`FeaturePreviewFixtures.kt`, `PlatformNavigationShellTests.swift`, `KotlinExportAliases.swift`, and `wiki/architecture-and-modules.md`—and guarantees Wave 5 writes `config/compose/stability.conf` once against frozen FQNs before Wave 6 archives the steady state.)*

---

## 8. Risks & Mitigations

| Risk | Impact | Mitigation |
| :--- | :--- | :--- |
| **Swift Export generic erasure** on any shared sealed sub-state | Breaks Swift 6 strict concurrency or forces unsafe `as?` casts in Apple ViewModels | Hard rule from Wave 0: all exported sealed types MUST be concrete and non-generic (`PaginationState`, `PhotoSearchTabState`, `ProfilePhotosTabState`, etc.), and finite `SearchFilters` options use concrete `enum class` types; verified on BOTH `iosApp` and `macosApp` every wave. |
| **Silent dropped updates** from `updateStateIf<T>` | Orthogonal reactive streams (like `isFavorite`) silently dropped during `Loading`/`Error` | Restrict `updateStateIf<T>` strictly to branch-gated transitions; keep orthogonal streams on outer persistent shells; document rule in Wave 0 wiki + skill. |
| **Nested `ExportedKotlinPackages` alias misses** | Apple build breaks when new sealed sub-states live outside a module's `rootPackage` | Centralize all out-of-`rootPackage` aliases (`RandomPhotoState`, `CollectionDetailState`, `CollectionHeaderState`, `CollectionPhotosState`) in [`KotlinExportAliases.swift`](../../iosApp/iosApp/App/KotlinExportAliases.swift); keep `SearchFilters` enums inside `:feature-search`'s `rootPackage`. |
| **Sparse unit-test coverage in Wave 4** (`UserProfileViewModel`: 5 tests, `UnifiedSearchViewModel`: 9 tests) | Regressions during large reducer refactors (17 and 25 `updateState` sites) | Enforce test-first backfill inside Wave 4 before refactoring reducers; preserve `SearchScreenInsetsTest.kt` outer-shell `.copy()` coverage. |
| **UX regressions on detail/feed/filter transitions** | Scroll reset, IME dismissal, lost Frame-0 hero or detented inspector sheet, broken filter chips | Keep `isRefreshing`/`pagination` inside `Content`, chrome on outer shells, Frame-0 `Ready` seeding intact, and run [`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md) on Waves 2, 3, and 4. |
| **Over-broad Compose `stability.conf` wildcards or global `List` declaration** | Silently breaks recomposition for mutable caches (`NavigationPreviewCache`), `*ViewModel`s, or `MutableList`/`ArrayList` UI state (`Navigator`, charts) | Strictly enforce Section 5.4 safe-scope rules in Wave 5 (single-wildcard `model.*` only; explicit `UiState`/sub-state FQNs; never `model.**`, `presentation.**`, or `kotlin.collections.List`) and verify via `-PcomposeCompilerReports=true` + `ConventionPluginsTest`. |

---

## 9. Resolved Architectural Decisions

All four architectural review decisions have been resolved by the user and locked into this blueprint (**`Status: Decomposed`**, child specs `124`–`130` approved in `specs/`):

1. **`FavoritesState` Locked to 3 Branches (Wave 1)**: `FavoritesState` uses strictly 3 branches (`Loading | Empty | Content(photos)`), preserving today's Room read-error snackbar `UiEffect` without adding an inline `Error` branch.
2. **Sequential 7-Spec Execution with Explicit Dependencies**: Specs execute strictly sequentially (`Wave 0 → Wave 1 → Wave 2 → Wave 3 → Wave 4 → Wave 5 → Wave 6 Finalization`) with no parallel `3a`/`3b` or `4a`/`4b` split; **every spec explicitly declares `Depends On`** pointing to its immediate predecessor.
3. **`CollectionDetail` Header-Error UX Parity (Wave 3)**: `CollectionDetailState` uses **Hybrid dual-stream** (`CollectionHeaderState` + `CollectionPhotosState` + `isRefreshing`) with an **inline retryable header error banner/header** on both Android (`CollectionDetailScreen`) and Apple (`CollectionDetailView`), keeping `CollectionPhotosState.Content` visible and resilient when the header fails.
4. **Both Follow-Ups Included In Scope**:
   * **`SearchFilters` Non-Nullable Typed Modeling (Folded into Wave 4)**: Replace nullable `color: String?` and `orientation: String?` (plus `UnifiedSearchIntent.SelectColor`/`SelectOrientation`) with Swift Export-friendly concrete `enum class` types (`SearchColorFilter`, `SearchOrientationFilter`, optional `SearchOrderBy`) using non-nullable `apiValue: String` + `ANY("")` sentinel, preserving secondary `constructor()` for Swift Export and converting `.apiValue.ifEmpty { null }` at the `SearchRepository` boundary (reducing total `UiState` nullables from 15 to **0**).
   * **Android Compose `stabilityConfigurationFiles` (Dedicated Wave 5)**: Add `config/compose/stability.conf` wired via `build-logic` (`AndroidApplicationConventionPlugin` and `AndroidComposeLibraryConventionPlugin` using Kotlin 2.5.0's plural `stabilityConfigurationFiles` + opt-in `-PcomposeCompilerReports=true`) across `:androidApp`, `:android-core-ui`, and `:android-feature-details` once Wave 4 freezes all sealed `UiState` FQNs, strictly excluding `model.cache`, `*ViewModel`, and global `kotlin.collections.List`.
