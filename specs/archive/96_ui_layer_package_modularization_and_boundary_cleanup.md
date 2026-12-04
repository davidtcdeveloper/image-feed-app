# Specification 96: UI Layer Intra-Module Modularization & Boundary Cleanup (Option A)

**Status:** Implemented (Final)

* **Parent Research:** None *(in-session UI modularization evaluation)*
* **Depends On:** None *(builds on archived Specs 46–49, 82–89, and 95)*
* **Disjoint Ownership:** Workstream A (`androidApp/**`) and Workstream B (`iosApp/iosApp/**`, `iosApp/iosAppTests/**`) touch strictly disjoint files and may be executed sequentially or in parallel without merge conflicts.
* **Target Files:**
  * **Android (`androidApp/src/main/java/com/example/imagefeed/android/`):**
    * `AdaptiveUtils.kt` → `adaptive/AdaptiveUtils.kt` *(moved)*
    * `FeedScreen.kt` → `features/feed/FeedScreen.kt` *(moved)*
    * `CollectionsFeedScreen.kt` → `features/collections/CollectionsFeedScreen.kt` *(moved)*
    * `CollectionDetailScreen.kt` → `features/collections/CollectionDetailScreen.kt` *(moved)*
    * `FavoritesScreen.kt` → `features/favorites/FavoritesScreen.kt` *(moved)*
    * `SearchScreen.kt` → `features/search/SearchScreen.kt` *(moved)*
    * `search/*.kt` (`SearchDiscoveryView.kt`, `SearchFiltersSheet.kt`, `SearchHeader.kt`, `SearchResultCards.kt`) → `features/search/*.kt` *(moved)*
    * `PhotoDetailsScreen.kt`, `PhotoDetailPlaceholder.kt`, `details/*.kt` (`PhotoActionToolbar.kt`, `PhotoCanvasPane.kt`, `PhotoDetailsChrome.kt`, `PhotoDetailsLayouts.kt`, `PhotoInspectorPane.kt`, `StatisticsChart.kt`) → `features/details/*.kt` *(moved)*
    * `UserProfileScreen.kt`, `profile/*.kt` (`UserInsightsView.kt`, `UserProfileHeader.kt`, `UserProfileTabs.kt`) → `features/profile/*.kt` *(moved)*
    * `components/StatItem.kt` *(new — extracted from `details/PhotoInspectorPane.kt` & `details/StatisticsChart.kt`)*
    * `theme/Shape.kt` & `designsystem/ExpressiveShapes.kt` *(modified — break bidirectional cycle)*
    * `designsystem/FloatNavigationChrome.kt` *(modified — decouple from `navigation/Routes.kt`)*
    * `designsystem/PreviewScaffold.kt` *(new — extracted from `preview/UiPreviewFixtures.kt`)*
    * `preview/UiPreviewFixtures.kt` *(split into `preview/CorePreviewFixtures.kt` + `features/details/DetailsPreviewFixtures.kt` + `preview/FeaturePreviewFixtures.kt`)*
    * `navigation/Routes.kt`, `navigation/NavigationSections.kt`, `MainActivity.kt` *(modified — package imports, `Flow<Unit>` reselect streams, centralized `MetroHelper` wiring & preview seeding)*
    * `components/PhotoCard.kt`, `components/CollectionMosaicCard.kt`, `util/AnimationUtils.kt` *(modified — import `adaptive.*` instead of root package)*
    * `androidApp/src/test/**` (`AdaptiveUtilsTest.kt` → `adaptive/AdaptiveUtilsTest.kt`, `details/PhotoCanvasZoomMathTest.kt` → `features/details/PhotoCanvasZoomMathTest.kt`, new `UiPackageBoundaryTest.kt`) & `androidApp/src/androidTest/**` (`FloatNavigationChromeTest.kt`, `PhotoDetailsImmersiveTest.kt`, `ComposeUiModernizationTest.kt`, `SearchScreenInsetsTest.kt` — updated package imports & generic destination items)
  * **Apple (`iosApp/iosApp/`):**
    * `App/` *(new folder)*: `iOSApp.swift`, `ContentView.swift`, `MacOSContentView.swift` *(moved)*, `AppDependencies.swift` *(new)*
    * `Navigation/` *(new folder)*: `AppNavigationDestinations.swift` *(split from `DesignSystem/AppNavigation.swift`)*, `TabShells.swift` *(new — `PhotosFeedTabView`, `FavoritesTabView`, `CollectionsFeedTabView`, `SearchTabView` hosting `NavigationStack`, `.appNavigationDestinations`, and legacy iOS 17 hero overlay)*, `PlatformNavigationShell.swift` *(moved from `DesignSystem/`)*, `FloatingTabCapsule.swift` *(moved)*, `LegacyHeroOverlayModifier.swift` *(new)*
    * `DesignSystem/`: `NavigationContracts.swift` *(split from `AppNavigation.swift` + `openRootSearch`, `searchFocusTrigger`, `adaptiveTabBarVisibility` from `PlatformNavigationShell.swift`, and `@Environment(\.previewSeeder)`)*, `MetricCard.swift` *(new — extracted from `PhotoInspectorView.swift` & `UserProfileView.swift`)*, `CategoryTabButton.swift` *(new — extracted from `PhotosFeedView.swift`)*, `FeedScrollTracking.swift` *(new — extracted from `PhotosFeedView.swift`)*, `GlassToastPill.swift` *(new — extracted from `PhotoDetailsViewModel.swift` & `PhotoDetailsView.swift`)*, `AdaptiveLayoutHelper.swift`, `AnimationPrimitives.swift`, `AppErrorLocalization.swift`, `KFImage.swift` *(moved into `DesignSystem/`)*, `PhotoGridCard.swift`, `PhotoMasonryGrid.swift`, `PlatformToolbarButton.swift`, `MacOSHorizontalScrollBridge.swift`, `SurfaceTokens.swift` *(kept/updated)*
    * `Features/Feed/`: `PhotosFeedView.swift`, `FeedViewModel.swift` *(moved & decoupled — pure `PhotosFeedView` without `NavigationStack`/`.appNavigationDestinations`/`PhotoDetailsView`/`CapsuleScrollCoordinator`)*
    * `Features/Collections/`: `CollectionsFeedView.swift`, `CollectionsFeedViewModel.swift`, `CollectionDetailView.swift`, `CollectionDetailViewModel.swift` *(moved & decoupled)*
    * `Features/Favorites/`: `FavoritesView.swift`, `FavoritesViewModel.swift` *(moved & decoupled — pure `FavoritesView` without `NavigationStack`/`.appNavigationDestinations`/`PhotoDetailsView`/`CapsuleScrollCoordinator`)*
    * `Features/Search/`: `SearchView.swift`, `SearchViewModel.swift`, `SearchTopicCard.swift` *(moved & decoupled)*
    * `Features/Details/`: `PhotoDetailsView.swift`, `PhotoDetailsViewModel.swift`, `PhotoInspectorView.swift` *(moved & decoupled)*
    * `Features/Profile/`: `UserProfileView.swift`, `UserProfileViewModel.swift` *(moved & decoupled)*
    * `Preview/`: `UIPreviewFixtures.swift` *(moved)*
    * `iosApp/iosAppTests/PlatformNavigationShellTests.swift`, `iosApp/iosAppTests/UIVisualSnapshotTests.swift` *(modified if initializer signatures change)*
  * **Docs & Skills (on completion):** `wiki/architecture-and-modules.md`, `wiki/design-systems-and-navigation.md`, `wiki/business-rules.md`, `wiki/performance-and-memory.md`, `.agents/skills/android-m3-design/SKILL.md`, `.agents/skills/ios-glass-design/SKILL.md`, `.agents/skills/ui-visual-review/SKILL.md`, `.agents/skills/localization/SKILL.md` *(link updates only)*

---

## 1. Overview & Problem Statement

While shared KMP business logic is cleanly modularized across 10 vertical modules (`:core-*` and `:feature-*`) behind `:shared` (Specs 46–49, 95), both native UI shells remain flat single-module trees with cross-feature leaks, bidirectional package/layer cycles, and hardwired DI lookups:

### Android (`:androidApp`) Leaks & Cycles
1. **Cross-feature import (`profile` → `details`)**: [`UserInsightsView.kt`](../androidApp/src/main/java/com/example/imagefeed/android/profile/UserInsightsView.kt) imports `StatItem` (defined in `details/PhotoInspectorPane.kt`) and `formatStatValue` (defined in `details/StatisticsChart.kt`).
2. **DI singleton leakage in 4 screens**: `MetroHelper` is called directly inside [`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt) (default VM + `MetroHelper.seedUserPreview`), [`CollectionDetailScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/CollectionDetailScreen.kt), [`UserProfileScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/UserProfileScreen.kt), and [`SearchScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/SearchScreen.kt), bypassing the navigation composition root (`NavigationSections.kt`).
3. **DesignSystem / Theme / Preview cycles**:
   * `theme/Shape.kt` ↔ `designsystem/ExpressiveShapes.kt` (`Shape.kt` imports `ExpressiveShapes.*` and `PolygonShape`; `ExpressiveShapes.kt` imports `ExpressiveShapeTokens`).
   * `designsystem/` (`ExpressiveShapes.kt`, `FloatNavigationChrome.kt`) → `preview/UiPreviewFixtures.kt` (`PreviewScaffold`) → `details/` (`FloatingActionToolbar`, `PhotoCanvasPane`) and all 6 feature `*State` types.
   * `designsystem/FloatNavigationChrome.kt` → `navigation/Routes.kt` (`AppRoute`, `TopLevelDestination`, `TOP_LEVEL_DESTINATIONS`).
4. **Navigation leakage into feature screens**: `AppRoute` / `NavKey` (`SharedFlow<NavKey>?`) leak into [`FeedScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/FeedScreen.kt), [`FavoritesScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/FavoritesScreen.kt), [`CollectionsFeedScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/CollectionsFeedScreen.kt), [`SearchScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/SearchScreen.kt), and [`search/SearchResultCards.kt`](../androidApp/src/main/java/com/example/imagefeed/android/search/SearchResultCards.kt) solely to filter scroll-to-top reselection events.
5. **Flat root package**: 8 top-level UI files (`FeedScreen`, `CollectionsFeedScreen`, `CollectionDetailScreen`, `FavoritesScreen`, `SearchScreen`, `PhotoDetailsScreen`, `PhotoDetailPlaceholder`, `UserProfileScreen`) plus [`AdaptiveUtils.kt`](../androidApp/src/main/java/com/example/imagefeed/android/AdaptiveUtils.kt) sit in root `com.example.imagefeed.android`, causing upward root imports from `components/PhotoCard.kt`, `components/CollectionMosaicCard.kt`, `util/AnimationUtils.kt`, `details/PhotoInspectorPane.kt`, `details/PhotoDetailsChrome.kt` (`PHOTO_DETAILS_INSPECT_ORB_TAG`, `PHOTO_HIDDEN_ATTRIBUTION_PILL_TAG`), and `preview/UiPreviewFixtures.kt`.

### Apple (`iosApp/iosApp` — shared with `macosApp`) Leaks & Cycles
1. **Cross-feature widget (`Profile` → `Details`)**: [`UserProfileView.swift`](../iosApp/iosApp/UserProfileView.swift) uses `MetricCard` defined inside [`PhotoInspectorView.swift`](../iosApp/iosApp/PhotoInspectorView.swift) and duplicates `formatMetric(_:)`.
2. **Cross-feature control (`Search` → `Feed`)**: [`SearchView.swift`](../iosApp/iosApp/SearchView.swift) uses `CategoryTabButton` defined inside [`PhotosFeedView.swift`](../iosApp/iosApp/PhotosFeedView.swift).
3. **Cross-feature scroll & toast helpers (`Favorites` → `Feed` & `Details`)**: [`FavoritesView.swift`](../iosApp/iosApp/FavoritesView.swift) and [`FavoritesViewModel.swift`](../iosApp/iosApp/FavoritesViewModel.swift) depend on `FeedScrollOffsetKey` / `FeedScrollTrackingModifier` from `PhotosFeedView.swift` and `ToastBanner` / `GlassToastPill` from `PhotoDetailsViewModel.swift` / `PhotoDetailsView.swift`.
4. **Cross-feature screen instantiation & tab-shell coupling**: `PhotosFeedView.swift` (`PhotosFeedTabView`) and `FavoritesView.swift` (`FavoritesTabView`) own `NavigationStack`, invoke `.appNavigationDestinations(...)`, and directly instantiate `PhotoDetailsView` for the iOS 17 `#unavailable(iOS 18.0)` hero overlay fallback (unlike `CollectionsFeedView` and `SearchView`, whose `*TabView` shells live outside the feature files).
5. **`DesignSystem` ↔ `Features` cycle**: [`DesignSystem/AppNavigation.swift`](../iosApp/iosApp/DesignSystem/AppNavigation.swift) mixes pure navigation contracts (`AppRoute`, `AppNavigationDefaults`, `heroNamespace`) with `NavigationPreviewSeeder` (`MetroHelper.shared`, called statically from `DesignSystem/PhotoGridCard.swift` and 4 feature views) and `AppNavigationDestinationsModifier` (which instantiates `CollectionDetailView`, `SearchView`, `PhotoDetailsView`, `UserProfileView`), creating a cycle with `DesignSystem/PhotoGridCard.swift` and all 6 features.
6. **Shell / legacy chrome coupling**: [`DesignSystem/PlatformNavigationShell.swift`](../iosApp/iosApp/DesignSystem/PlatformNavigationShell.swift) instantiates root [`FloatingTabCapsule.swift`](../iosApp/iosApp/FloatingTabCapsule.swift) while also defining feature-consumed contracts (`adaptiveTabBarVisibility`, `openRootSearch`, `searchFocusTrigger`), and `PhotosFeedTabView` / `FavoritesTabView` accept `CapsuleScrollCoordinator?` directly (calling both `handleScroll(offset:)` and `.onDisappear { coordinator?.expand() }`).
7. **Hardwired `MetroHelper.shared` in all 7 Swift ViewModels**: `FeedViewModel` (plus `getRandomPhotoViewModel()` + preview seeding), `CollectionsFeedViewModel`, `CollectionDetailViewModel`, `FavoritesViewModel`, `SearchViewModel`, `UserProfileViewModel`, and `PhotoDetailsViewModel` call `MetroHelper.shared` directly instead of accepting injected KMP ViewModel factories.
8. **Flat directory layout**: 25 of 32 Swift source files sit flat in `iosApp/iosApp/`.

---

## 2. Options Evaluated

* **Option A (This Spec — Recommended Baseline): Intra-Module Package/Folder Modularization & Boundary Cleanup**
  * Keeps 1 Android UI module (`:androidApp`) and 1 shared Apple source tree (`iosApp/iosApp` compiling into both `iosApp` and `macosApp`), organized into strict one-way layers: `App/Navigation → Features/* → DesignSystem/Components/Theme/Adaptive/Util`.
  * *Benefits:* Eliminates all 13 identified cross-feature leaks and cycles across both platforms with zero Gradle/Xcode build graph overhead, zero `nonTransitiveRClass` fragmentation, zero Compose Preview Sidecar multi-module friction, and zero Swift Package / `.framework` linkage risk. Also establishes the mandatory clean boundary prerequisite for Option B.
  * *Trade-off:* Package/folder boundaries are enforced by convention and automated import-boundary tests rather than physical compiler module boundaries.
* **Option B ([Spec 97](../97_android_selective_ui_module_extraction.md) — Optional Follow-Up): Selective Android Physical Module Extraction (`:android-core-ui` + `:android-feature-details`)**
  * Builds directly on Spec 96 to physically isolate the Design System and Google Maps (`play-services-maps`, `maps-compose`, `R.raw.map_style_dark`) into two Android Compose library modules while keeping Apple on Option A.
* **Option C (Rejected): Full 6-Feature Physical UI Module Split (Android + Apple SwiftPM Local Packages)**
  * Extracting 6 Android UI Gradle modules + 6+ Apple SwiftPM local packages for a 32-file SwiftUI app and ~45-file Compose app adds disproportionate Gradle configuration/R-class boilerplate, SwiftPM `shared.framework` binary-target linking complexity across iOS/macOS, and `Localizable.xcstrings` bundle plumbing for negligible incremental build gains.

---

## 3. Architecture & Workstreams

Target strictly acyclic UI dependency graph (both platforms):

```mermaid
graph TD
    App["App Shell & Composition Root (MainActivity / ContentView / MacOSContentView)"]
    Nav["Navigation & Destinations (NavigationSections / AppNavigationDestinations / PlatformNavigationShell)"]
    Feat["Features/* (feed, collections, favorites, search, details, profile)"]
    DS["DesignSystem / Components / Theme / Adaptive / Util"]
    KMP["Shared KMP (:shared / :core-model / :feature-*)"]

    App --> Nav
    App --> Feat
    App --> DS
    Nav --> Feat
    Nav --> DS
    Feat --> DS
    Feat --> KMP
    DS --> KMP
```

### Workstream A: Android (`:androidApp`) Package Modularization & Leak Cleanup
1. **Reorganize Packages (strictly acyclic hierarchy)**:
   * Keep root `com.example.imagefeed.android` strictly for `ImageFeedApplication.kt` and `MainActivity.kt`.
   * Move `AdaptiveUtils.kt` into `adaptive/` (`com.example.imagefeed.android.adaptive`) and move `AdaptiveUtilsTest.kt` into `androidApp/src/test/.../adaptive/`; update `components/PhotoCard.kt`, `components/CollectionMosaicCard.kt`, `util/AnimationUtils.kt`, and `features/details/PhotoInspectorPane.kt`.
   * Move `androidApp/src/test/.../details/PhotoCanvasZoomMathTest.kt` into `androidApp/src/test/.../features/details/` so package-internal details symbols resolve cleanly.
   * Move all 6 feature UIs under `features/<feature>/` (`com.example.imagefeed.android.features.<feature>`):
     * `features/feed/`: `FeedScreen.kt`
     * `features/collections/`: `CollectionsFeedScreen.kt`, `CollectionDetailScreen.kt`
     * `features/favorites/`: `FavoritesScreen.kt`
     * `features/search/`: `SearchScreen.kt`, `SearchDiscoveryView.kt`, `SearchFiltersSheet.kt`, `SearchHeader.kt`, `SearchResultCards.kt`
     * `features/details/`: `PhotoDetailsScreen.kt`, `PhotoDetailPlaceholder.kt`, `PhotoActionToolbar.kt`, `PhotoCanvasPane.kt`, `PhotoDetailsChrome.kt`, `PhotoDetailsLayouts.kt`, `PhotoInspectorPane.kt`, `StatisticsChart.kt`
     * `features/profile/`: `UserProfileScreen.kt`, `UserInsightsView.kt`, `UserProfileHeader.kt`, `UserProfileTabs.kt`
   * Preserve `com.example.imagefeed.android.navigation` untouched so [`androidApp/proguard-rules.pro`](../../androidApp/proguard-rules.pro) (`-keep class com.example.imagefeed.android.navigation.AppRoute*`) remains valid.
2. **Extract Shared Metrics Primitive**:
   * Move `StatItem` (from `details/PhotoInspectorPane.kt`) and `formatStatValue` (from `details/StatisticsChart.kt`) into `components/StatItem.kt` (`com.example.imagefeed.android.components`), removing the `profile` → `details` import in `UserInsightsView.kt`.
3. **Eliminate `MetroHelper` from Feature Screens**:
   * Remove `MetroHelper` default ViewModel parameters from `PhotoDetailsScreen.kt`, `CollectionDetailScreen.kt`, `UserProfileScreen.kt`, and `SearchScreen.kt` (making `viewModel` an explicit required parameter supplied by `NavigationSections.kt`, matching `FeedScreen`, `CollectionsFeedScreen`, and `FavoritesScreen`, and dropping the now-unused `photoId: String` parameter from `PhotoDetailsScreen`'s stateful overload to maintain zero compiler warnings).
   * Change `PhotoDetailsScreen`'s `onUserClick` boundary callback to pass `User` (or seed via caller callback) so `NavigationSections.kt` owns `MetroHelper.seedUserPreview(user)` consistently across every feature entry point.
4. **Break DesignSystem / Theme / Preview / Navigation Cycles**:
   * **Theme ↔ DesignSystem**: Move `PolygonShape`, `MorphPolygonShape`, and polygon vertex constants (`APERTURE_VERTEX_COUNT`, `SCALLOP_VERTEX_COUNT`) into `theme/Shape.kt` so `theme/` has zero imports from `designsystem/`, while `designsystem/ExpressiveShapes.kt` depends strictly one-way on `theme/` (updating imports in `PhotoActionToolbar.kt`, `SearchHeader.kt`, and `FloatNavigationChromeTest.kt`).
   * **DesignSystem → Navigation**: Introduce generic `NavigationDestinationItem<T>(val key: T, val icon: ImageVector, val label: String)` in `designsystem/FloatNavigationChrome.kt`, parameterize `FloatingBottomNavigationBar<T>` and `ExpressiveNavigationRail<T>` over `<T>`, map `TOP_LEVEL_DESTINATIONS` to `NavigationDestinationItem` using `stringResource(dest.labelRes)` in `MainActivity.kt` (and `SearchScreenInsetsTest.kt`) so production strings remain 100% localized, and switch `FloatNavigationChrome.kt` `@Preview` blocks to a private preview enum with fixture labels (avoiding `:androidApp` `R.string.nav_tab_*` coupling in `designsystem/`).
   * **DesignSystem → Preview → Features**: Extract `PreviewScaffold` into `designsystem/PreviewScaffold.kt` (depending only on `theme/`, `adaptive/`, and `designsystem/`). Split `preview/UiPreviewFixtures.kt` into `preview/CorePreviewFixtures.kt` (`:core-model` entities only), `features/details/DetailsPreviewFixtures.kt` (details states + details component `@Preview`s moved out of `UiPreviewFixtures.kt`), and `preview/FeaturePreviewFixtures.kt` (remaining feature states).
5. **Remove `AppRoute` / `NavKey` Leakage from Feature Screens**:
   * Replace `reselectEvents: SharedFlow<NavKey>?` in `FeedScreen`, `FavoritesScreen`, `CollectionsFeedScreen`, `SearchScreen`, and `SearchResultCards` with `reselectEvents: Flow<Unit>? = null`.
   * Filter `navigator.reselectEvents` per destination inside `NavigationSections.kt` (e.g., `remember(navigator.reselectEvents) { navigator.reselectEvents.filter { it == AppRoute.Feed }.map { } }`).
6. **Guard Architectural Boundaries with a Unit Test**:
   * Add a lightweight JVM source-import architectural test (e.g., `UiPackageBoundaryTest.kt` in `androidApp/src/test`) asserting zero cross-feature imports (`features.<x>` ↔ `features.<y>`), zero `MetroHelper` imports under `features/`, `designsystem/`, `components/`, `theme/`, `adaptive/`, `util/`, and zero `theme` → `designsystem` or `designsystem` → `navigation`/`features` imports.

### Workstream B: Apple (`iosApp/iosApp`) Folder Modularization & Leak Cleanup
1. **Reorganize `iosApp/iosApp/` Subfolders (preserving `Assets.xcassets` & `Localizable.xcstrings` at root)**:
   * `App/`: `iOSApp.swift`, `ContentView.swift`, `MacOSContentView.swift`, and `AppDependencies.swift` (composition root constructing production `MetroHelper.shared` factories and preview seeders).
   * `Navigation/`: `AppNavigationDestinations.swift`, `TabShells.swift` (`PhotosFeedTabView`, `FavoritesTabView`, `CollectionsFeedTabView`, `SearchTabView`), `PlatformNavigationShell.swift`, `FloatingTabCapsule.swift`, `LegacyHeroOverlayModifier.swift`.
   * `DesignSystem/`: Existing 5 design-system files (`SurfaceTokens.swift`, `PhotoGridCard.swift`, `PhotoMasonryGrid.swift`, `PlatformToolbarButton.swift`, `MacOSHorizontalScrollBridge.swift`) + `NavigationContracts.swift` + moved shared utilities (`AdaptiveLayoutHelper.swift`, `AnimationPrimitives.swift`, `AppErrorLocalization.swift`, `KFImage.swift`) + newly extracted shared primitives (`MetricCard.swift`, `CategoryTabButton.swift`, `FeedScrollTracking.swift`, `GlassToastPill.swift`).
   * `Features/{Feed,Collections,Favorites,Search,Details,Profile}/`: Each feature's View(s) and ViewModel.
   * `Preview/`: `UIPreviewFixtures.swift`.
   * Regenerate `iosApp/iosApp.xcodeproj` via `xcodegen generate --spec iosApp/project.yml` (which scans `sources: [iosApp]` recursively for both `iosApp` and `macosApp`).
2. **Extract Cross-Feature Shared Primitives into `DesignSystem/`**:
   * `DesignSystem/MetricCard.swift`: Move `MetricCard` out of `PhotoInspectorView.swift` and consolidate the duplicated `formatMetric(_:)` helper from `PhotoInspectorView.swift` and `UserProfileView.swift`.
   * `DesignSystem/CategoryTabButton.swift`: Move `CategoryTabButton` out of `PhotosFeedView.swift` (shared by `PhotosFeedView` and `SearchView`).
   * `DesignSystem/FeedScrollTracking.swift`: Move `FeedScrollOffsetKey` and `FeedScrollTrackingModifier` out of `PhotosFeedView.swift` (shared by `PhotosFeedView` and `FavoritesView`).
   * `DesignSystem/GlassToastPill.swift`: Move `ToastBanner` (from `PhotoDetailsViewModel.swift`) and `GlassToastPill` (from `PhotoDetailsView.swift`) into `DesignSystem/` (shared by `PhotoDetailsView` and `FavoritesView`).
3. **Decouple Navigation, Shell & Legacy iOS 17 Overlay**:
   * Split `DesignSystem/AppNavigation.swift` and `PlatformNavigationShell.swift` contracts cleanly:
     * `DesignSystem/NavigationContracts.swift`: Pure `AppRoute`, `AppNavigationDefaults`, `heroNamespace`, `openRootSearch`, `searchFocusTrigger`, `adaptiveTabBarVisibility(hideOnModernOS:)`, and an injectable `@Environment(\.previewSeeder)` struct/closure (defaulting to no-op in previews/tests and wired to `MetroHelper.shared` at the `App/` root; retain `NavigationPreviewSeeder` static façade in `Navigation/` for `PlatformNavigationShellTests.swift` compatibility). Migrate all 6 static `NavigationPreviewSeeder.seed*` call sites (`DesignSystem/PhotoGridCard.swift`, `CollectionDetailView.swift`, `CollectionsFeedView.swift`, `SearchView.swift`, `UserProfileView.swift`) to `@Environment(\.previewSeeder)`.
     * `Navigation/AppNavigationDestinations.swift`: `AppNavigationDestinationsModifier` instantiating feature views with injected factories from `AppDependencies`.
     * `Navigation/TabShells.swift`: Host `PhotosFeedTabView`, `FavoritesTabView`, `CollectionsFeedTabView`, and `SearchTabView` (moving `NavigationStack`, `.appNavigationDestinations(...)`, and the iOS 17 `#unavailable(iOS 18.0)` `LegacyHeroOverlayModifier` out of `PhotosFeedView.swift` and `FavoritesView.swift`), leaving pure `PhotosFeedView` (`Features/Feed/`) and `FavoritesView` (`Features/Favorites/`) driven solely by callbacks (`onPhotoSelect`, `onUserSelect`, `onScrollOffsetChange`, `onScrollReset`).
   * Move `PlatformNavigationShell.swift` (shell views, `AppRootTab`, `CapsuleScrollCoordinator`, `legacyCapsuleCoordinator`) and `FloatingTabCapsule.swift` together into `Navigation/`. Replace `coordinator: CapsuleScrollCoordinator?` in `PhotosFeedView` and `FavoritesView` with `onScrollOffsetChange: ((CGFloat) -> Void)? = nil` and `onScrollReset: (() -> Void)? = nil` (preserving `.onDisappear { coordinator?.expand() }` parity via `Navigation/TabShells.swift`).
   * Extract the iOS 17 `#unavailable(iOS 18.0)` hero detail overlay (`PhotoDetailsView` presentation + `LegacyHeroOverlaySyncModifier` / `FavoritesLegacyHeroSyncModifier`) into `Navigation/LegacyHeroOverlayModifier.swift`, eliminating all direct `PhotoDetailsView(...)` and `.appNavigationDestinations(...)` references from `Features/Feed/` and `Features/Favorites/`.
4. **Inject KMP ViewModel Factories into All 7 Swift ViewModels**:
   * Update all 7 `@MainActor @Observable` Swift ViewModels (`FeedViewModel`, `CollectionsFeedViewModel`, `CollectionDetailViewModel`, `FavoritesViewModel`, `SearchViewModel`, `UserProfileViewModel`, `PhotoDetailsViewModel`) to accept KMP ViewModel factory closures (and for `FeedViewModel`, a random-photo VM factory + preview-seeding closure) instead of calling `MetroHelper.shared` directly inside `Features/*`.
   * Wire all production `MetroHelper.shared` calls exclusively inside `App/AppDependencies.swift` and `Navigation/AppNavigationDestinations.swift` (propagated via `@Environment(\.appDependencies)` with safe defaults so existing `#if DEBUG` preview initializers and `UIVisualSnapshotTests.swift` continue working unchanged).

---

## 4. Constraints, Wiki & Skill Impact

* **Constraints & Invariants**:
  * Pure structural/boundary refactor: **zero visual, UX, navigation, localization, or Unsplash API behavior changes** on Android, iOS, or macOS.
  * Preserve `macosApp` compile safety across every moved/edited Swift file (`#if os(iOS)` / `#if os(macOS)` guards intact; `iosApp` and `macosApp` share `iosApp/iosApp`).
  * Preserve `MviViewModel` lifecycle teardown (`viewModel(key = ...)` on Android; lazy `@State` + `deinit` `viewModel.clear()` on Apple) and Swift 6 concurrency (`@MainActor @Observable`, `MainActor.assumeIsolated`, `@ObservationIgnored nonisolated(unsafe)`).
  * Preserve `androidApp/proguard-rules.pro` (`com.example.imagefeed.android.navigation.AppRoute*`), `androidApp/src/main/AndroidManifest.xml`, and `benchmark/` package name (`com.example.imagefeed.android`).
  * Zero compiler warnings, zero dead imports/code, zero `ktlint` / `detekt` / `swiftformat` / `swiftlint` regressions.
* **Wiki Impact**:
  * Update moved file links and UI folder structure notes in [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md), [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md), [`wiki/business-rules.md`](../../wiki/business-rules.md), and [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md).
* **Skill Impact**:
  * Link-path updates only (no net-new rules) for moved canonical exemplar files in [`.agents/skills/android-m3-design/SKILL.md`](../../.agents/skills/android-m3-design/SKILL.md), [`.agents/skills/ios-glass-design/SKILL.md`](../../.agents/skills/ios-glass-design/SKILL.md), [`.agents/skills/ui-visual-review/SKILL.md`](../../.agents/skills/ui-visual-review/SKILL.md), and [`.agents/skills/localization/SKILL.md`](../../.agents/skills/localization/SKILL.md).

---

## 5. Acceptance Criteria

### Android
- [x] All 6 Android feature UIs live under `com.example.imagefeed.android.features.{feed,collections,favorites,search,details,profile}`, `AdaptiveUtils.kt` lives under `adaptive/`, and root `com.example.imagefeed.android` contains only `ImageFeedApplication.kt` and `MainActivity.kt`.
- [x] `StatItem` and `formatStatValue` live in `components/StatItem.kt`; `features/profile/UserInsightsView.kt` has zero imports from `features/details/`.
- [x] Zero `MetroHelper` references exist inside `features/**`, `designsystem/**`, `components/**`, `theme/**`, `adaptive/**`, or `util/**`; all `MetroHelper` calls remain centralized in `MainActivity.kt` and `navigation/NavigationSections.kt`.
- [x] Zero cycles exist between `theme/`, `designsystem/`, `preview/`, `navigation/`, and `features/**` (`theme/Shape.kt` does not import `designsystem/`; `designsystem/FloatNavigationChrome.kt` does not import `navigation/`; `designsystem/PreviewScaffold.kt` and `preview/CorePreviewFixtures.kt` do not import `features/**`).
- [x] Zero `AppRoute` or `NavKey` imports exist inside `features/**`; scroll-to-top reselection uses per-screen `Flow<Unit>?` mapped in `NavigationSections.kt`.
- [x] `UiPackageBoundaryTest.kt` passes in `:androidApp:testDebugUnitTest`, guarding all package-layer invariants automatically.

### Apple (`iosApp` & `macosApp`)
- [x] `iosApp/iosApp/` is organized into `App/`, `Navigation/`, `DesignSystem/`, `Features/{Feed,Collections,Favorites,Search,Details,Profile}/`, and `Preview/` with `Assets.xcassets` and `Localizable.xcstrings` retained at root, and `iosApp/iosApp.xcodeproj` is cleanly regenerated via `xcodegen generate --spec iosApp/project.yml`.
- [x] `MetricCard` (with shared `formatMetric`), `CategoryTabButton`, `FeedScrollOffsetKey` / `FeedScrollTrackingModifier`, and `ToastBanner` / `GlassToastPill` live in `DesignSystem/`, with zero cross-feature references between `Features/*`.
- [x] `PhotosFeedView.swift` and `FavoritesView.swift` are pure feature views with zero direct references to `PhotoDetailsView`, `CapsuleScrollCoordinator`, or `.appNavigationDestinations` (tab `NavigationStack` shells, iOS 17 hero overlay, and scroll-offset / `.onDisappear` reset wiring live in `Navigation/`).
- [x] `DesignSystem/NavigationContracts.swift` hosts pure contracts (`AppRoute`, `AppNavigationDefaults`, `heroNamespace`, `openRootSearch`, `searchFocusTrigger`, `adaptiveTabBarVisibility`, `@Environment(\.previewSeeder)`) with zero references to `Features/*` or `MetroHelper.shared`; `PhotoGridCard` and all feature views use `@Environment(\.previewSeeder)` instead of static `NavigationPreviewSeeder`; `AppNavigationDestinationsModifier`, `TabShells`, `PlatformNavigationShell`, and `FloatingTabCapsule` reside in `Navigation/`.
- [x] Zero direct `MetroHelper.shared` calls exist inside `Features/**` or `DesignSystem/**`; all 7 Swift ViewModels accept injected KMP ViewModel factory closures wired from `App/AppDependencies.swift` / `Navigation/AppNavigationDestinations.swift`.

### Cross-Platform Parity & Quality Gates
- [x] Android builds, unit tests, androidTest compilation, `ktlintCheck`, and `detekt` pass with zero warnings.
- [x] Both `iosApp` (iOS Simulator) and `macosApp` (macOS arm64) build and pass `iosAppTests` / `macosAppTests` (`PlatformNavigationShellTests`, `AdaptiveLayoutHelperTests`, `UIVisualSnapshotTests`), plus `swiftformat --lint .` and `swiftlint`.
- [x] Before/After visual parity confirmed via ephemeral snapshots (`ui-visual-review` gate) showing zero unintended visual regressions.

---

## 6. Verification Plan

1. **Before / After Visual Review Baseline ([`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md))**:
   * Capture representative Android Compose Preview Sidecar snapshots (`FeedScreen`, `PhotoDetailsScreen`, `FloatNavigationChrome`) and Apple Mode A snapshots (`UIVisualSnapshotTests` on iOS Simulator & macOS) before and after refactoring to confirm zero visual drift.
2. **Android Build, Unit Tests, Instrumented Test Compilation & Lint (unsandboxed)**:
   ```bash
   ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt
   ```
3. **Apple Project Generation, Dual-Target Build, Unit/Snapshot Tests & Lint (unsandboxed)**:
   ```bash
   xcodegen generate --spec iosApp/project.yml
   xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO
   xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=<SIMULATOR_UDID>' -only-testing:iosAppTests CODE_SIGNING_ALLOWED=NO
   xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO
   xcodebuild test -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' -only-testing:macosAppTests CODE_SIGNING_ALLOWED=NO
   swiftformat --lint . && swiftlint lint iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests
   ```
   *(Resolve `<SIMULATOR_UDID>` via `xcrun simctl list devices available` per `ui-visual-review/SKILL.md`.)*
4. **Boundary Audit (grep checks)**:
   * Verify zero `MetroHelper` hits in `androidApp/src/main/java/com/example/imagefeed/android/{features,designsystem,components,theme,adaptive,util}/` and `iosApp/iosApp/{Features,DesignSystem}/`.
   * Verify zero cross-feature imports in Android `features/*`, and zero `PhotoDetailsView`, `CapsuleScrollCoordinator`, `appNavigationDestinations`, or static `NavigationPreviewSeeder` references in `iosApp/iosApp/Features/**` and `iosApp/iosApp/DesignSystem/**`.

---

## 7. Verification Record

### Verified
* `./gradlew allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt` — passed (`BUILD SUCCESSFUL`, including `UiPackageBoundaryTest`, zero warnings on refactored code).
* `xcodegen generate --spec iosApp/project.yml && swiftformat --lint . && swiftlint lint iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests` — passed (`0/44` files require formatting, `0` serious SwiftLint violations, zero warnings on new files).
* `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1B214EFF-707E-4B1C-82C1-998FE6226C59' -only-testing:iosAppTests CODE_SIGNING_ALLOWED=NO` — passed (`19 tests, 0 failures`, zero Swift compiler warnings).
* `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' -only-testing:macosAppTests CODE_SIGNING_ALLOWED=NO` — passed (`19 tests, 0 failures`, zero Swift compiler warnings).
* Boundary grep checks — `0` `MetroHelper` hits outside Android composition root (`MainActivity.kt`, `NavigationSections.kt`) and Apple `App/` + `Navigation/`; `0` cross-feature/shell-coupling code references in Apple `Features/` and `DesignSystem/`.
* Visual parity (`ui-visual-review`) — Before/After snapshots captured and inspected across Android Compose Preview Sidecar (`5` previews), iOS Simulator Mode A (`22` PNGs), and macOS Mode A (`13` PNGs) with zero layout or contrast drift.

### Unverified / Gaps
* Android instrumentation test execution (`:androidApp:connectedDebugAndroidTest`) on a live AVD/device (verified via `:androidApp:compileDebugAndroidTestKotlin`).
* Apple Mode B window-server UI tests (`iosAppUITests`) and legacy iOS 17–25 / macOS 14–15 simulator runtimes (host Xcode ships iOS 27.2 runtime; `#unavailable(iOS 18.0)` / `#unavailable(iOS 26.0)` fallbacks verified via compilation against `deploymentTarget` `17.0` / `14.0`).
