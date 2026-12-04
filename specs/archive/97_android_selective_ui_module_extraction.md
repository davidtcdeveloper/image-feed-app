# Specification 97: Selective Android UI Physical Module Extraction (Option B)

**Status:** Implemented (Final)

* **Parent Research:** None *(in-session UI modularization evaluation)*
* **Depends On:** [Spec 96](96_ui_layer_package_modularization_and_boundary_cleanup.md) *(Option A intra-module boundary cleanup; Apple remains on Option A)*
* **Disjoint Ownership:** Strictly Android & Gradle build files (`build-logic/**`, `gradle/**`, `settings.gradle.kts`, root `build.gradle.kts`, `android/core-ui/**`, `android/feature-details/**`, `androidApp/**`). Zero overlap with `iosApp/**` or shared `:core-*` / `:feature-*` / `:shared` KMP modules.
* **Target Files:**
  * **Build Infrastructure & Version Catalog:**
    * [`settings.gradle.kts`](../../settings.gradle.kts) *(add flat `:android-core-ui` → `android/core-ui` and `:android-feature-details` → `android/feature-details`)*
    * [`build.gradle.kts`](../../build.gradle.kts) *(add `alias(libs.plugins.android.library) apply false`)*
    * [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml) *(add `kotlin-compose-gradlePlugin` library coordinate & `imagefeed-android-compose-library` plugin alias)*
    * [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts) *(add `compileOnly(libs.kotlin.compose.gradlePlugin)` & register `androidComposeLibrary`)*
    * `build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt` *(new)*
    * [`build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) *(add TestKit coverage for `imagefeed.android.compose.library`)*
  * **New Module `:android-core-ui` (`android/core-ui/`):**
    * `android/core-ui/build.gradle.kts` *(new)*
    * `android/core-ui/src/main/java/com/example/imagefeed/android/{adaptive,components,designsystem,theme,util,preview}/**` *(moved from `androidApp`)*
    * `android/core-ui/src/main/res/values/{strings.xml,plurals.xml}` *(new — core-ui + 8 shared cross-feature `R.*` keys)*
    * `android/core-ui/src/test/**` *(moved: `AdaptiveUtilsTest`, `ExpressiveShapesUnitTest`, `DynamicThemeTest`, `BlurHashDecoderTest`, `PaginationFlowTest`; new split: `SatinProgressiveBlurTest`)*
    * `android/core-ui/src/androidTest/**` *(moved & decoupled: `FloatNavigationChromeTest` using local `NavigationDestinationItem` fixtures without `AppRoute`/`PhotoDetailPlaceholder`; split `ConnectedToggleGroup` [decoupled from `SearchFilters`] / `ExpressiveLoadingIndicator` / `ImageFeedTheme` assertions from `ComposeUiModernizationTest`)*
  * **New Module `:android-feature-details` (`android/feature-details/`):**
    * `android/feature-details/build.gradle.kts` *(new)*
    * `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/**` *(moved from `androidApp`, including `PhotoDetailsScreen.kt`, `PhotoDetailPlaceholder.kt`, `DetailsPreviewFixtures.kt`, and `Photo*`/`StatisticsChart.kt`)*
    * `android/feature-details/src/main/res/raw/map_style_dark.json` *(moved from `androidApp`)*
    * `android/feature-details/src/main/res/values/strings.xml` *(new — details-exclusive strings)*
    * `android/feature-details/src/test/**` *(moved: `PhotoCanvasZoomMathTest` zoom/pan/morph tests)*
    * `android/feature-details/src/androidTest/**` *(moved: `PhotoDetailsImmersiveTest` + `PhotoDetailPlaceholder` assertion split from `FloatNavigationChromeTest`; split `PhotoInspectorPane` assertions from `ComposeUiModernizationTest`)*
  * **App Shell (`androidApp/`):**
    * [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts) *(depend on `:android-core-ui` & `:android-feature-details`; remove `play-services-maps` & `maps-compose`; keep `GOOGLE_MAPS_API_KEY` manifest placeholder)*
    * [`androidApp/src/main/res/values/strings.xml`](../../androidApp/src/main/res/values/strings.xml) & [`plurals.xml`](../../androidApp/src/main/res/values/plurals.xml) *(prune moved keys)*
    * `androidApp/src/main/java/**` *(update `R` imports under `android.nonTransitiveRClass=true`)*
    * `androidApp/src/androidTest/java/com/example/imagefeed/android/{ComposeUiModernizationTest.kt,SearchScreenInsetsTest.kt}` & `androidApp/src/test/**` *(updated imports, split tests, and narrowed `UiPackageBoundaryTest.kt`)*
  * **Docs & Skills (on completion):** `wiki/architecture-and-modules.md`, `wiki/design-systems-and-navigation.md`, `wiki/business-rules.md`, `wiki/performance-and-memory.md`, `README.md`, `.agents/skills/android-m3-design/SKILL.md`, `.agents/skills/ui-visual-review/SKILL.md`, `.agents/skills/verification-and-linting/SKILL.md`, `.agents/skills/localization/SKILL.md`

---

## 1. Overview & Problem Statement

After [Spec 96](96_ui_layer_package_modularization_and_boundary_cleanup.md) establishes clean, acyclic package boundaries inside `:androidApp`, two concrete Android-specific pressures remain that physical Gradle library boundaries solve uniquely well:

1. **Compiler-Enforced Design System Boundary**: Keeping `designsystem/`, `components/`, `theme/`, `adaptive/`, and `util/` inside `:androidApp` still allows accidental imports of `:shared`, `:feature-*`, or Jetpack Navigation 3 (`AppRoute`/`NavKey`) unless caught by convention tests. Physically isolating `:android-core-ui` with a dependency on `:core-model` alone makes architectural violations a compile error.
2. **Isolating Heavy Google Maps Dependencies & Raw Assets**: [`PhotoInspectorPane.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoInspectorPane.kt) is the **sole consumer** across the entire repository of `com.google.android.gms:play-services-maps`, `com.google.maps.android:maps-compose`, and `res/raw/map_style_dark.json`. Extracting `:android-feature-details` removes Google Maps from `:androidApp`'s compile classpath, shrinks `:androidApp`'s incremental compilation unit, and isolates the most complex Android screen (8 Kotlin files, pinch-to-zoom canvas, bottom sheet, charts, and Maps) into an independently compiled and tested Compose library module.

Meanwhile, **Apple (`iosApp` / `macosApp`) stays on Option A** (Spec 96's folder/boundary modularization inside `iosApp/iosApp`): splitting 32 Swift files into local SwiftPM packages would introduce `shared.framework` binary-target linking complexity across iOS/macOS targets and `Localizable.xcstrings` bundle plumbing without commensurate build-time or SDK-isolation payoff (Apple uses built-in `MapKit`, with zero third-party SDK weight to isolate).

---

## 2. Options Evaluated

* **Option A ([Spec 96](96_ui_layer_package_modularization_and_boundary_cleanup.md)): Intra-Module Package/Folder Modularization Only**
  * Keeps 13 Gradle modules; enforces boundaries via conventions and `UiPackageBoundaryTest`. Lowest build complexity, but `:androidApp` retains Google Maps on its compile classpath and has no physical compiler boundary around the Android Design System.
* **Option B (This Spec — Selective Android Physical Extraction + Apple on Option A)**
  * Grows the Gradle build minimally from **13 → 15 modules** by extracting only the two high-leverage Android UI modules (`:android-core-ui` and `:android-feature-details`), using flat logical Gradle project names (`settings.gradle.kts` `.projectDir` mapping per Spec 95 `avoid_empty_projects`) and a dedicated `imagefeed.android.compose.library` convention plugin preserving `ADR-11`'s single-classloader contract.
  * *Trade-off:* Introduces `android.nonTransitiveRClass=true` resource splitting across 3 Android modules, multi-module Compose Preview Sidecar session references, and one additional convention plugin + TestKit test.
* **Option C (Rejected): Extract All 6 Android Feature UIs as Physical Gradle Modules**
  * Growing from 13 → 20 modules when 4 of the remaining 5 Android screens are single-file screens (`FeedScreen`, `FavoritesScreen`, `CollectionsFeedScreen`, `CollectionDetailScreen`) with zero exclusive third-party SDKs adds Gradle sync/configuration and `R`-class import overhead that outweighs incremental compile gains.

---

## 3. Architecture & Workstreams

Target Android module graph (13 → 15 total Gradle modules; Apple unchanged):

```mermaid
graph TD
    App[":androidApp (MainActivity, Navigation 3, 5 feature UIs, GOOGLE_MAPS_API_KEY manifest)"]
    DetailsUI[":android-feature-details (PhotoDetails UI + play-services-maps + maps-compose + map_style_dark)"]
    CoreUI[":android-core-ui (DesignSystem, Components, Theme, Adaptive, Util, CorePreviewFixtures)"]
    Shared[":shared (Metro ApplicationGraph)"]
    FeatDetails[":feature-details (PhotoDetailsViewModel)"]
    CoreMvi[":core-mvi"]
    CoreModel[":core-model"]

    App --> DetailsUI
    App --> CoreUI
    App --> Shared
    DetailsUI --> CoreUI
    DetailsUI --> FeatDetails
    DetailsUI --> CoreMvi
    DetailsUI --> CoreModel
    CoreUI --> CoreModel
```

### Workstream A: Gradle `build-logic` Convention Plugin & Settings Wiring
1. **Preserve ADR-11 Single-Classloader Contract**:
   * In root [`build.gradle.kts`](../../build.gradle.kts), add `alias(libs.plugins.android.library) apply false` (`libs.plugins.android.library` is already declared in `gradle/libs.versions.toml`).
   * In [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml):
     * Add `kotlin-compose-gradlePlugin = { group = "org.jetbrains.kotlin", name = "compose-compiler-gradle-plugin", version.ref = "kotlin" }` under `[libraries]`.
     * Add `imagefeed-android-compose-library = { id = "imagefeed.android.compose.library" }` under `[plugins]`.
   * In [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts), add `compileOnly(libs.kotlin.compose.gradlePlugin)` and register `androidComposeLibrary` (`id = "imagefeed.android.compose.library"`).
2. **Author `AndroidComposeLibraryConventionPlugin.kt`**:
   * Apply `com.android.library` (leveraging AGP `9.4.1` `android.builtInKotlin=true`, without legacy `org.jetbrains.kotlin.android`), `org.jetbrains.kotlin.plugin.compose`, and `imagefeed.quality`.
   * Configure `com.android.build.api.dsl.LibraryExtension`: `compileSdk` via `configureFromCatalog(androidSdkConfig())`, `defaultConfig.minSdk = sdk.minSdk`, `defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"`, `compileOptions` Java `17`, and `buildFeatures.compose = true`.
   * Configure `KotlinAndroidProjectExtension` with `jvmToolchain(17)`.
3. **Register Flat Project Coordinates (`avoid_empty_projects`)**:
   * In [`settings.gradle.kts`](../../settings.gradle.kts), map:
     ```kotlin
     include(":android-core-ui")
     project(":android-core-ui").projectDir = file("android/core-ui")
     include(":android-feature-details")
     project(":android-feature-details").projectDir = file("android/feature-details")
     ```
   * Zero synthesized `:android` intermediate project.
4. **Extend `ConventionPluginsTest.kt`**:
   * Add a Gradle TestKit functional test verifying `imagefeed.android.compose.library` configures `LibraryExtension`, Compose compilation, `ktlint`/`detekt`, and configuration-cache reuse cleanly.

### Workstream B: Extract `:android-core-ui` (`android/core-ui`)
1. **Namespace & Build Script**:
   * `namespace = "com.example.imagefeed.android.core.ui"`; plugins: `alias(libs.plugins.imagefeed.android.compose.library)`.
   * Dependencies: `api(project(":core-model"))`, Compose BOM (`ui`, `ui-graphics`, `ui-tooling-preview`, `material3`, `material3-window-size`, `material-icons-core`, `material-icons-extended`), `androidx-window`, `coil-compose`, `debugImplementation(libs.androidx.compose.ui.tooling)`, `debugImplementation(libs.androidx.compose.ui.test.manifest)`, plus unit/androidTest dependencies (`kotlin-test-junit`, `kotlinx-coroutines-test`, `androidx-compose-ui-test-junit4`, `androidx-test-ext-junit`).
   * Explicitly **excludes** `:shared`, `:feature-*`, Navigation 3 (`navigation3-*`), `material3-adaptive*`, `coil-network-okhttp`, and Google Maps.
2. **Move Source Tree**:
   * Move `adaptive/`, `components/` (including `StatItem.kt`), `designsystem/` (including `PreviewScaffold.kt`), `theme/`, `util/`, and `preview/CorePreviewFixtures.kt` from `androidApp` into `android/core-ui/src/main/java/com/example/imagefeed/android/...` (preserving Kotlin package names to minimize import churn across `:androidApp` and `:android-feature-details`).
3. **Move Core & Shared `res/` under `android.nonTransitiveRClass=true`**:
   * Move core-ui-exclusive string keys (`collections_curator_avatar_accessibility`, `collections_preview_1_accessibility`, `collections_preview_2_accessibility`, `error_network`, `error_not_found`, `error_server`, `error_timeout`, `error_unknown`, `feed_randomize_accessibility`, `feed_shake_loading`, `feed_user_profile_accessibility`, `nav_rail_collapse_accessibility`, `nav_rail_expand_accessibility`, `nav_rail_state_collapsed`, `nav_rail_state_expanded`).
   * Curate the **8 verified cross-feature `R.*` keys** into `android/core-ui/src/main/res/values/{strings.xml,plurals.xml}`:
     1. `R.plurals.collections_photos_count`
     2. `R.string.action_retry`
     3. `R.string.collections_curated_by`
     4. `R.string.content_desc_back`
     5. `R.string.details_bookmark_remove`
     6. `R.string.details_bookmark_removed`
     7. `R.string.details_metric_peak`
     8. `R.string.search_user_card_view_profile_accessibility`

### Workstream C: Extract `:android-feature-details` (`android/feature-details`)
1. **Namespace & Build Script**:
   * `namespace = "com.example.imagefeed.android.feature.details"`; plugins: `alias(libs.plugins.imagefeed.android.compose.library)`.
   * Dependencies: `implementation(project(":android-core-ui"))`, `implementation(project(":core-model"))`, `implementation(project(":core-mvi"))`, `implementation(project(":feature-details"))`, Compose BOM + UI/Material3/Icons/Tooling Preview, `androidx-lifecycle-runtime-compose`, `androidx-navigationevent-compose`, `coil-compose`, `libs.play.services.maps`, `libs.maps.compose`, plus test/debug tooling dependencies.
   * Explicitly **excludes** `:shared` and Navigation 3 (`navigation3-*`).
2. **Move Source Tree & Resources**:
   * Move `features/details/**` (`PhotoDetailsScreen.kt`, `PhotoDetailPlaceholder.kt`, `PhotoActionToolbar.kt`, `PhotoCanvasPane.kt`, `PhotoDetailsChrome.kt`, `PhotoDetailsLayouts.kt`, `PhotoInspectorPane.kt`, `StatisticsChart.kt`, `DetailsPreviewFixtures.kt`) into `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/`.
   * Move `androidApp/src/main/res/raw/map_style_dark.json` → `android/feature-details/src/main/res/raw/map_style_dark.json`.
   * Move all details-exclusive `details_*` strings plus `content_desc_map_launcher`, `content_desc_photographer_avatar`, and `content_desc_share` into `android/feature-details/src/main/res/values/strings.xml`, referencing the 8 shared keys via `import com.example.imagefeed.android.core.ui.R as CoreUiR`.
3. **Update `:androidApp`**:
   * Add `implementation(project(":android-core-ui"))` and `implementation(project(":android-feature-details"))` in [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts).
   * Remove `implementation(libs.play.services.maps)` and `implementation(libs.maps.compose)` from [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts).
   * Keep `<meta-data android:name="com.google.android.geo.API_KEY" android:value="${GOOGLE_MAPS_API_KEY}" />` in [`androidApp/src/main/AndroidManifest.xml`](../../androidApp/src/main/AndroidManifest.xml) and lazy `manifestPlaceholders` wiring in `androidApp/build.gradle.kts`.
   * Prune moved `strings.xml` / `plurals.xml` keys from `:androidApp` and wire `CoreUiR` aliases in `:androidApp` files consuming the shared keys.

### Workstream D: Test Migration, Splitting & Multi-Module Preview Sidecar Readiness
1. **Unit Tests (`src/test`)**:
   * Move `AdaptiveUtilsTest.kt`, `ExpressiveShapesUnitTest.kt`, `DynamicThemeTest.kt`, `BlurHashDecoderTest.kt`, and `PaginationFlowTest.kt` to `:android-core-ui/src/test`.
   * Split `PhotoCanvasZoomMathTest.kt`: move zoom/pan tests (`clampPanOffset`, `calculateDoubleTapTarget`) to `:android-feature-details/src/test/java/com/example/imagefeed/android/features/details/PhotoCanvasZoomMathTest.kt`, and extract `canApplyProgressiveBlur` assertions into `:android-core-ui/src/test/java/com/example/imagefeed/android/designsystem/SatinProgressiveBlurTest.kt`.
   * Keep `NavigatorTest.kt` and `UiPackageBoundaryTest.kt` in `:androidApp/src/test` (narrowing `UiPackageBoundaryTest.kt` to guard the remaining 5 `:androidApp` feature packages `feed`/`collections`/`favorites`/`search`/`profile`, since `:android-core-ui` and `:android-feature-details` boundaries are now physically compiler-enforced).
2. **Instrumented Tests (`src/androidTest`)**:
   * Split & move `FloatNavigationChromeTest.kt`: move `FloatingBottomNavigationBar`, `ExpressiveNavigationRail`, `ApertureRandomizeButton`, and `PolygonShape`/`MorphPolygonShape` assertions to `:android-core-ui/src/androidTest` using local `NavigationDestinationItem<TestTab>` fixtures (removing `AppRoute`, `TOP_LEVEL_DESTINATIONS`, and `:androidApp` `R.string.nav_tab_*` references); move the `PhotoDetailPlaceholder()` + `R.string.details_placeholder_prompt` assertion into `:android-feature-details/src/androidTest`.
   * Move `PhotoDetailsImmersiveTest.kt` → `:android-feature-details/src/androidTest`.
   * Split `ComposeUiModernizationTest.kt`: move `PhotoInspectorPane` test into `:android-feature-details/src/androidTest`; move `ConnectedToggleGroup` (decoupled from `:feature-search`'s `SearchFilters` so it asserts raw selected values directly) / `ExpressiveLoadingIndicator` / `ImageFeedTheme` tests into `:android-core-ui/src/androidTest`; retain the M3 `SearchBar` test in `:androidApp/src/androidTest`.
   * Update `SearchScreenInsetsTest.kt` in `:androidApp/src/androidTest` for `:android-core-ui` imports.
3. **Compose Preview Sidecar Multi-Module Support**:
   * Verify `CorePreviewFixtures` (`:android-core-ui`), `DetailsPreviewFixtures` (`:android-feature-details`), and `FeaturePreviewFixtures` (`:androidApp`) compile and render cleanly through the Compose Preview Sidecar across all 3 Gradle module references (`gradle://.?:androidApp@debug`, `gradle://.?:android-core-ui@debug`, `gradle://.?:android-feature-details@debug`).

---

## 4. Constraints, Wiki & Skill Impact

* **Constraints & Invariants**:
  * **ADR-11 Compliance**: Zero `subprojects {}` blocks; `compileOnly(...)` plugin dependencies in `build-logic:convention`; `apply false` in root `build.gradle.kts`; `14/15` non-KSP modules pass `-Dorg.gradle.unsafe.isolated-projects=true` cleanly (`:core-database` KSP `2.3.6` deferral per `ISS-006` unchanged).
  * **Spec 95 Compliance**: Zero empty intermediate Gradle projects (`:android` must not exist); zero configuration-time `Provider.get()` / `.orNull` calls; `build-logic` TestKit suite stays green.
  * **Zero Behavioral / Visual Regression**: Pure Android module extraction; `androidApp/proguard-rules.pro` (retaining Maps keep rules in `androidApp/proguard-rules.pro` or migrating them to `:android-feature-details`'s `consumer-rules.pro` via `defaultConfig.consumerProguardFiles`), Baseline Profile target (`:benchmark`, backed by `benchmark` buildType `matchingFallbacks += listOf("release")`), and `GOOGLE_MAPS_API_KEY` manifest placeholder behavior remain unchanged.
  * **Apple Untouched**: Zero edits under `iosApp/**` (verify Apple targets still build cleanly if any shared build script changes).
* **Wiki Impact**:
  * Update [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (module graph, 15-module topology, `imagefeed.android.compose.library`, Isolated Projects `14/15` status), [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md), [`wiki/business-rules.md`](../../wiki/business-rules.md) (`PhotoActionToolbar.kt`, `PaginationFlowTest.kt` links), [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md) (`AdaptiveUtils.kt`, `CollectionMosaicCard.kt`, `PhotoCard.kt`, `SurfaceTokens.kt`, `AnimationUtils.kt`, `BlurHashDecoder.kt` links), and [`README.md`](../../README.md).
* **Skill Impact**:
  * [`.agents/skills/ui-visual-review/SKILL.md`](../../.agents/skills/ui-visual-review/SKILL.md): Document multi-module Compose Preview Sidecar references (`gradle://.?:androidApp@debug`, `gradle://.?:android-core-ui@debug`, `gradle://.?:android-feature-details@debug`) and updated fixture links.
  * [`.agents/skills/verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md): Add `:android-core-ui` and `:android-feature-details` unit/androidTest tasks to the Android verification command.
  * [`.agents/skills/android-m3-design/SKILL.md`](../../.agents/skills/android-m3-design/SKILL.md) & [`.agents/skills/localization/SKILL.md`](../../.agents/skills/localization/SKILL.md): Update canonical file links (`android/core-ui/...`, `android/feature-details/...`, non-transitive `R` resource split).

---

## 5. Acceptance Criteria

- [x] `settings.gradle.kts` registers flat `:android-core-ui` (`android/core-ui`) and `:android-feature-details` (`android/feature-details`) with zero empty intermediate projects (`./gradlew projects` lists exactly 15 concrete projects).
- [x] `imagefeed.android.compose.library` convention plugin exists in `build-logic/convention`, preserves ADR-11's single-classloader contract (`compileOnly(libs.kotlin.compose.gradlePlugin)` + root `alias(libs.plugins.android.library) apply false`), and passes Gradle TestKit verification in `ConventionPluginsTest.kt`.
- [x] `:android-core-ui` compiles with `:core-model` as its sole KMP project dependency (zero `:shared`, `:feature-*`, Navigation 3, or Google Maps dependencies).
- [x] `:android-feature-details` compiles as the sole consumer of `play-services-maps`, `maps-compose`, and `R.raw.map_style_dark`, with `play-services-maps` and `maps-compose` removed from `androidApp/build.gradle.kts` while `GOOGLE_MAPS_API_KEY` remains lazily wired in `:androidApp`'s `AndroidManifest.xml`.
- [x] All Android resources resolve cleanly under `android.nonTransitiveRClass=true` with zero duplicate resource keys across `:android-core-ui`, `:android-feature-details`, and `:androidApp`, and the 8 shared cross-feature `R.*` keys curated inside `:android-core-ui`.
- [x] All migrated and split unit tests (`testDebugUnitTest`) and instrumented test compilations (`compileDebugAndroidTestKotlin`) pass across `:android-core-ui`, `:android-feature-details`, and `:androidApp`.
- [x] Live Compose Preview Sidecar smoke check renders at least one `@Preview` from each of `:android-core-ui`, `:android-feature-details`, and `:androidApp`, with Before/After visual parity confirmed.
- [x] Incremental compile-time validation is recorded in the Verification Record (comparing clean/incremental `:android-feature-details:compileDebugKotlin` and `:androidApp:compileDebugKotlin` timings and confirming configuration-cache reuse).
- [x] `./gradlew -p build-logic :convention:ktlintCheck :convention:test`, `./gradlew allTests ktlintCheck detekt`, and release R8/Baseline Profile wiring (`:androidApp:assembleDebug`, `:androidApp:minifyReleaseWithR8` or `:androidApp:assembleRelease` dry-check if keystoreless) pass with zero warnings.

---

## 6. Verification Plan

1. **Build-Logic Lint & TestKit Suite (unsandboxed)**:
   ```bash
   ./gradlew -p build-logic :convention:ktlintCheck :convention:test
   ```
2. **Project Tree, Configuration Cache & Full Android/KMP Verification (unsandboxed)**:
   ```bash
   ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew projects
   ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew allTests \
     :android-core-ui:testDebugUnitTest :android-core-ui:compileDebugAndroidTestKotlin \
     :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin \
     :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin \
     ktlintCheck detekt :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64
   ```
3. **Configuration Cache Reuse & Incremental Compile-Time Measurement (unsandboxed)**:
   * Run `:androidApp:assembleDebug` twice consecutively and verify `Configuration cache entry reused.`
   * Measure incremental compile time for a comment/body edit inside `:android-feature-details` (`:android-feature-details:compileDebugKotlin` vs. `:androidApp:compileDebugKotlin` up-to-date/ABI-skipped) and for an edit inside `:androidApp` (confirming `:android-feature-details` and `:android-core-ui` remain `UP-TO-DATE`).
4. **Live Compose Preview Sidecar Multi-Module Smoke Check ([`ui-visual-review`](../../.agents/skills/ui-visual-review/SKILL.md))**:
   * Render `@Preview` functions via `POST <URL>/api/session` for:
     * `gradle://.?:android-core-ui@debug` (e.g., `FloatNavigationChrome` / `ApertureRandomizeButton`)
     * `gradle://.?:android-feature-details@debug` (e.g., `PhotoDetailsScreen` / `PhotoDetailPlaceholder`)
     * `gradle://.?:androidApp@debug` (e.g., `FeedScreen` / `SearchScreen`)
   * Inspect rendered PNGs with `read_file` to confirm non-blank rendering and zero resource-resolution errors under `nonTransitiveRClass=true`.
5. **Apple Regression Sanity Check (unsandboxed, since root `build.gradle.kts` / `settings.gradle.kts` changed)**:
   ```bash
   xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO
   xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO
   ```

---

## 7. Verification Record

### Verified
- **Build-Logic & Project Topology**:
  - `./gradlew -p build-logic :convention:ktlintCheck :convention:test` and `:convention:test --rerun-tasks` — **PASSED**
  - `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew projects` — **PASSED** (15 concrete projects, zero `:android` intermediate project)
- **Android, KMP, Lint & Release/Benchmark Builds**:
  - `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :android-core-ui:testDebugUnitTest :android-core-ui:compileDebugAndroidTestKotlin :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt` — **PASSED**
  - `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew allTests` — **PASSED** (314 tasks)
  - `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :androidApp:assembleRelease` — **PASSED**
  - `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :androidApp:assembleBenchmark :benchmark:assembleBenchmarkBenchmark` — **PASSED**
  - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO` — **PASSED**
  - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO` — **PASSED**
  - XML resource audit across `android/core-ui`, `android/feature-details`, and `androidApp` — 150 unique keys, 0 duplicates.
- **Configuration Cache Reuse & Incremental Compile-Time Validation**:
  - Two consecutive `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :androidApp:assembleDebug --console=plain` runs reused the configuration cache (`BUILD SUCCESSFUL in 502ms` and `481ms`).
  - Function-body edit inside `:android-feature-details` (`PhotoDetailPlaceholder.kt`): `:android-feature-details:compileDebugKotlin` (`0.511s`), `:androidApp:compileDebugKotlin` `UP-TO-DATE` (`0.014s`, ABI-skipped), `:android-core-ui:compileDebugKotlin` `UP-TO-DATE` (`0.004s`).
  - Function-body edit inside `:androidApp` (`FeedScreen.kt`): `:androidApp:compileDebugKotlin` (`0.578s`), `:android-core-ui:compileDebugKotlin` `UP-TO-DATE` (`0.004s`). Temporary edits reverted cleanly.
- **Compose Preview Sidecar Multi-Module Smoke Check**:
  - `gradle://.?:android-core-ui@debug` (`ApertureRandomizeButtonRestPreview`, `CompactFloatBottomBarLightPreview`) — rendered cleanly, non-blank.
  - `gradle://.?:android-feature-details@debug` (`PhotoDetailsCompactExpandedSheetPreview`, `PhotoDetailsScreenPreview`) — rendered cleanly with both `CoreUiR` and `DetailsR` strings resolved under `nonTransitiveRClass=true`.
  - `gradle://.?:androidApp@debug` (`SearchScreenPreview`, `FeedScreenPreview`) — rendered cleanly, non-blank.

### Unverified / Gaps
- Instrumented `androidTest` suites across `:android-core-ui`, `:android-feature-details`, and `:androidApp` were compiled (`compileDebugAndroidTestKotlin`) but not executed on a live Android emulator/device (`connectedDebugAndroidTest`).
- `-Dorg.gradle.unsafe.isolated-projects=true` still fails on `:core-database:kspAndroidMain` (`ISS-006` KSP 2.3.6 deferral); all Android UI modules (`:android-core-ui`, `:android-feature-details`, `:androidApp`) pass cleanly.
