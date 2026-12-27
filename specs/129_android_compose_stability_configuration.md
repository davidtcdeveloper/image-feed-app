# 129 — Android Compose `stabilityConfigurationFiles` via `build-logic`

* **Status:** Approved
* **Parent Research:** [`uistate_sealed_class_migration.md`](researches/uistate_sealed_class_migration.md)
* **Wave:** 5 (Sequential)
* **Depends On:** `128` ([`128_sealed_uistate_multitab_and_search_filters.md`](archive/128_sealed_uistate_multitab_and_search_filters.md))
* **Disjoint Ownership:** `config/compose/stability.conf`, `build-logic/convention/**`, `wiki/performance-and-memory.md`, `wiki/architecture-and-modules.md` *(zero Apple files)*

## Overview / Problem
Because `:core-model`, `:core-mvi`, and `:feature-*` stay cleanly decoupled from Jetpack Compose runtime annotations, the Android Compose compiler infers all `List<T>`-bearing immutable models (`Photo`, `PhotoCollection`, `Topic`, `User`, `PhotoStats`, `UserStats`) and all 8 finalized sealed `UiState` hierarchies as **Unstable**, forcing Strong Skipping Mode to fall back to reference equality (`===`) instead of structural `.equals()` skippability.

Now that Spec `128` (Wave 4) has frozen all 8 sealed `UiState`, sealed sub-state, and `SearchFilters` FQNs, we can author a single, strictly scoped `config/compose/stability.conf` and wire it once via `build-logic` across all 3 Android Compose modules (`:androidApp`, `:android-core-ui`, `:android-feature-details`) with opt-in compiler metrics reporting and zero Apple blast radius.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Centralized `config/compose/stability.conf` wired via `build-logic` (`stabilityConfigurationFiles` plural `ListProperty`)** | Zero Compose dependency in KMP core/feature modules; single source of truth across `:androidApp`, `:android-core-ui`, and `:android-feature-details`; Gradle Isolated Projects & configuration-cache safe | **Selected** *(locked by user review in parent research §5.4 & §9.4)* |
| **B. Add Compose runtime `@Immutable` annotations to `:core-model` / `:feature-*` or duplicate `composeCompiler {}` per Android module** | Pollutes pure KMP modules with Compose runtime or duplicates build config across 3 Gradle modules | Rejected *(violates module boundary hygiene)* |
| **C. Broad wildcards (`model.**`, `presentation.**`) or global `kotlin.collections.List`** | Unsafely marks mutable `NavigationPreviewCache`, `*ViewModel`s, and `MutableList`/`ArrayList` UI state (`Navigator.kt`, charts) as stable, silently skipping needed recompositions | Rejected *(soundness hazard)* |

## Architecture / Workstreams
1. **Author Strictly Scoped `config/compose/stability.conf`**:
   * Create `config/compose/stability.conf` (mirroring `config/detekt/detekt.yml`) containing **only** verified immutable `val`-only snapshot types, sealed hierarchies, and enums whose `List<T>` properties are never mutated in place:
     * `com.example.imagefeed.model.*` *(**single wildcard ONLY** — never `**`)*
     * `com.example.imagefeed.model.AppError.*`
     * `com.example.imagefeed.model.color.*`
     * `com.example.imagefeed.details.model.*`
     * `com.example.imagefeed.profile.model.*`
     * `com.example.imagefeed.presentation.mvi.PaginationState` and `com.example.imagefeed.presentation.mvi.PaginationState.*`
     * Explicit FQN list of all 8 finalized `UiState` types, their concrete sealed sub-states (listing **both** the base FQN and dotted `.*` nested wildcard for every sealed hierarchy, because Compose stability `*` does not cross `.`—e.g. `...FavoritesState` **and** `...FavoritesState.*`—covering `FavoritesState`, `RandomPhotoState`, `CollectionsFeedState`, `FeedState`, `TopicsState`, `FeedContentState`, `PhotoDetailsState`, `PhotoDetailsContent`, `DetailsSyncState`, `PhotoStatsState`, `CollectionDetailState`, `CollectionHeaderState`, `CollectionPhotosState`, `UserProfileState`, `ProfilePhotosTabState`, `ProfileCollectionsTabState`, `ProfileInsightsState`, `UnifiedSearchState`, `PhotoSearchTabState`, `CollectionSearchTabState`, `UserSearchTabState`), `SearchFilters`, and filter/tab enums (`SearchTab`, `ProfileTab`, `SearchColorFilter`, `SearchOrientationFilter`, `SearchOrderBy`).
   * **Hard Prohibitions (Documented in file header comments and enforced by verification)**:
     * **NEVER** add `com.example.imagefeed.model.**` (would cover mutable `model.cache.NavigationPreviewCache` and `CacheLock`).
     * **NEVER** add `com.example.imagefeed.presentation.**` (would cover mutable `*ViewModel` classes).
     * **NEVER** add `kotlin.collections.List` or `kotlin.collections.*` (Compose UI holds `MutableList<NavKey>` in `Navigator.kt` and `ArrayList<Offset>` in chart composables; leaf composables taking bare `List<T>` safely retain Strong Skipping `===`).
2. **Single-Point `build-logic` Wiring (`build-logic/convention`)**:
   * `libs.kotlin.compose.gradlePlugin` is already declared `compileOnly` in [`build-logic/convention/build.gradle.kts`](../build-logic/convention/build.gradle.kts).
   * Create `build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/ComposeStabilityConfig.kt` exposing an internal `Project.configureComposeStability()` helper:
     * Uses `pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose")` so non-Compose fixtures (such as [`ConventionPluginsTest.kt`](../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt)'s non-Compose `:androidApp` test) remain green.
     * Configures Kotlin 2.5.0's plural `ComposeCompilerGradlePluginExtension.stabilityConfigurationFiles`: resolve `val stabilityConfig = isolated.rootProject.projectDirectory.file("config/compose/stability.conf")` and guard `if (stabilityConfig.asFile.exists()) { stabilityConfigurationFiles.add(stabilityConfig) }` (mirroring [`QualityConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/QualityConventionPlugin.kt)'s `if (detektConfig.exists())` pattern so TestKit fixtures without `config/compose/stability.conf`—such as `ConventionPluginsTest`'s existing `:android-core-ui` fixture—remain green; singular `stabilityConfigurationFile` is removed in Kotlin 2.5.0).
     * Wires opt-in `reportsDestination` and `metricsDestination` under `layout.buildDirectory.dir("compose_compiler")` strictly when Gradle property `-PcomposeCompilerReports=true` is set (zero default build overhead; full Isolated Projects & configuration-cache compatibility via `providers.gradleProperty("composeCompilerReports")`).
   * Invoke `configureComposeStability()` from both [`AndroidApplicationConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt) (`:androidApp`) and [`AndroidComposeLibraryConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt) (`:android-core-ui`, `:android-feature-details`).
3. **Gradle TestKit Verification (`build-logic/convention/src/test`)**:
   * Extend [`ConventionPluginsTest.kt`](../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) to verify:
     * `stabilityConfigurationFiles` resolves `config/compose/stability.conf` when present and the Compose plugin is applied under `imagefeed.android.application` and `imagefeed.android.compose.library`, while existing TestKit fixtures without `config/compose/stability.conf` (including the existing `:android-core-ui` Compose fixture and non-Compose `:androidApp` fixture) continue passing cleanly.
     * Configuration-cache reuse passes cleanly (including with `-PcomposeCompilerReports=true`).
4. **Transitive Architecture State (`8/8` Sealed + Stable Compose Models — Code Complete) & Paired Living Doc Sync**:
   * **Transitive State**: All 8 `UiState` hierarchies, sealed sub-states, `SearchFilters`, and immutable `:core-model` snapshot models compile as Compose `stable` across all 3 Android Compose modules; ready for Wave 6 (`130`) finalization & archival.
   * Update [`wiki/performance-and-memory.md`](../wiki/performance-and-memory.md) (`## 3. Compose & SwiftUI Hot-Path Optimizations` → `### Android Compose`): document `config/compose/stability.conf` wired via `build-logic`, the safe-scope invariants (excluding `model.cache`, `*ViewModel`, and global `kotlin.collections.List`), and the opt-in `-PcomposeCompilerReports=true` verification flag.
   * Update [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md) (`## 5. Build Infrastructure`): note shared `config/compose/stability.conf` wiring in the `imagefeed.android.application` and `imagefeed.android.compose.library` convention plugin bullets.

## Target Files
* `config/compose/stability.conf` *(new)*
* `build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/ComposeStabilityConfig.kt` *(new)*
* [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt)
* [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt)
* [`build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt`](../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt)
* [`wiki/performance-and-memory.md`](../wiki/performance-and-memory.md)
* [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md)

## Wiki Impact
Updates [`wiki/performance-and-memory.md`](../wiki/performance-and-memory.md) (`## 3` Compose stability configuration, safe-scope rules, and `-PcomposeCompilerReports=true` flag) and [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md) (`## 5` convention plugin stability wiring).

## Skill Impact
None.

## Acceptance Criteria
- [ ] `config/compose/stability.conf` exists with strictly scoped immutable model, `PaginationState`, finalized `UiState` / sealed sub-state, `SearchFilters`, and enum FQNs, and contains **zero** occurrences of `model.**`, `presentation.**`, or `kotlin.collections.List`.
- [ ] `ComposeStabilityConfig.kt` configures Kotlin 2.5.0's plural `stabilityConfigurationFiles` (guarded with `stabilityConfig.asFile.exists()`) and opt-in `-PcomposeCompilerReports=true` reporting behind `pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose")`, wired from both `AndroidApplicationConventionPlugin` and `AndroidComposeLibraryConventionPlugin`.
- [ ] Compose compiler reports (`-PcomposeCompilerReports=true` on `:androidApp:compileReleaseKotlin`, `:android-core-ui:compileReleaseKotlin`, `:android-feature-details:compileReleaseKotlin`) confirm all 8 `UiState` types, their sealed sub-states, `SearchFilters`, and `:core-model` snapshot models are `stable`, screen composables are `skippable`, and `NavigationPreviewCache` / `*ViewModel` are **not** marked stable.
- [ ] `./gradlew -p build-logic :convention:ktlintCheck :convention:test` passes (including new TestKit assertions and configuration-cache reuse).
- [ ] `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true` and `./gradlew :androidApp:testDebugUnitTest :android-core-ui:testDebugUnitTest :android-feature-details:testDebugUnitTest ktlintCheck detekt` pass with zero warnings.
- [ ] `wiki/performance-and-memory.md` and `wiki/architecture-and-modules.md` are synced and `./scripts/verify.sh docs` passes.

## Verification Plan
* **Compose Stability Reports**: `./gradlew :androidApp:compileReleaseKotlin :android-core-ui:compileReleaseKotlin :android-feature-details:compileReleaseKotlin -PcomposeCompilerReports=true` and inspect `build/compose_compiler/*-classes.txt` and `*-composables.txt` across all 3 modules.
* **Convention Plugin Tests & Lint**: `./gradlew -p build-logic :convention:ktlintCheck :convention:test`
* **Isolated Projects & Android Unit/Static Checks**: `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true` and `./gradlew :androidApp:testDebugUnitTest :android-core-ui:testDebugUnitTest :android-feature-details:testDebugUnitTest ktlintCheck detekt`
* **Docs Hygiene**: `./scripts/verify.sh docs`
