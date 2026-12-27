# Architecture & Modules

The codebase uses a **Vertical Feature Ownership** modularization layout backed by a `:shared` umbrella framework, **compile-time Metro DI**, and **Shared MVI / Unidirectional Data Flow (UDF)**.

---

## 1. Module Topology & Dependency Graph

Completed across Specs 46–49 (`specs/archive/46_*` through `49_*`), the project cleanly separates shared core primitives, vertical feature slices, the Apple umbrella framework, and thin native UI shells:

```mermaid
graph TD
    subgraph Platform["Platform UI Shells (Thin Declarative Views)"]
        Android["androidApp (Nav 3 + 5 Feature UIs)"]
        AndroidDetailsUI[":android-feature-details (PhotoDetails UI + Maps)"]
        AndroidCoreUI[":android-core-ui (DesignSystem, Components, Theme)"]
        Apple["iosApp / macosApp (SwiftUI)"]
    end

    subgraph Umbrella["Assembly & Umbrella"]
        Shared[":shared (Swift Export Umbrella & Metro Graph)"]
        SharedWidget[":shared-widget (WidgetShared Swift Export & WidgetGraph)"]
    end

    subgraph Features["Vertical Feature Modules (VM + Repo + ApiClient + Fakes)"]
        Feed[":feature-feed"]
        Details[":feature-details"]
        Favorites[":feature-favorites"]
        Search[":feature-search"]
        Collections[":feature-collections"]
        Profile[":feature-profile"]
    end

    subgraph Core["Foundational Core Modules"]
        Agent[":core-agent (Capability Registry, Backpressure, MCP Adapter)"]
        Database[":core-database (Room KMP, BundledSQLiteDriver, FavoritesRepository)"]
        Network[":core-network (Ktor Engine, AppErrorMapper, PhotoDownloadTracker, CollectionsExt)"]
        Mvi[":core-mvi (MviViewModel, UiState, UiIntent, UiEffect)"]
        Model[":core-model (Photo, PhotoCollection, Topic, AppError, Statistics)"]
    end

    Android --> AndroidDetailsUI & AndroidCoreUI & Shared
    AndroidDetailsUI --> AndroidCoreUI & Details & Mvi & Model
    AndroidCoreUI --> Model
    Apple --> Shared
    Shared --> Agent & Feed & Details & Favorites & Search & Collections & Profile
    SharedWidget --> Network & Model
    Feed & Search & Collections & Profile --> Network & Mvi & Model
    Details & Favorites --> Database & Network & Mvi & Model
    Agent --> Model
    Database --> Model
    Network --> Model
```

* **Foundational Core (`:core-*`)**:
  * `:core-model`: Pure `@Serializable` domain entities ([`Photo.kt`](../core/model/src/commonMain/kotlin/com/example/imagefeed/model/Photo.kt), [`AppError.kt`](../core/model/src/commonMain/kotlin/com/example/imagefeed/model/AppError.kt), `PhotoCollection`, `Topic`, `Statistics`), shared HSL/hex tonal swatch & accent engine ([`PhotoColorEngine.kt`](../core/model/src/commonMain/kotlin/com/example/imagefeed/model/color/PhotoColorEngine.kt)), and ephemeral Frame-0 metadata LRU cache ([`NavigationPreviewCache.kt`](../core/model/src/commonMain/kotlin/com/example/imagefeed/model/cache/NavigationPreviewCache.kt), `maxEntries = 16`).
  * `:core-mvi`: Shared MVI contracts and lifecycle base class ([`MviViewModel.kt`](../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt)).
  * `:core-network`: Ktor client factory ([`HttpClientFactory.kt`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/HttpClientFactory.kt)), [`RandomPhotoApi.kt`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/RandomPhotoApi.kt) (shared by `:feature-feed` and `:shared-widget`), [`AppErrorMapper.kt`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/AppErrorMapper.kt), [`PhotoDownloadTracker.kt`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/PhotoDownloadTracker.kt), [`CollectionsExt.kt`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/CollectionsExt.kt), and [`AppScope.kt`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/di/AppScope.kt).
  * `:core-database`: Local Room KMP + `sqlite-bundled` storage ([`FavoritesDatabase.kt`](../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.kt), [`FavoritesRepository.kt`](../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/FavoritesRepository.kt)). KSP (`room-compiler`) runs exclusively inside `:core-database`; Android initializes context via [`SharedAndroidInitializer`](../shared/src/androidMain/kotlin/com/example/imagefeed/di/SharedAndroidInitializer.kt), and Apple scopes storage by bundle ID (honoring `IMAGEFEED_DATA_DIR` override) with an `InMemoryFavoritesRepository` fallback in bare Kotlin/Native test executables ([`FavoritesDatabase.apple.kt`](../core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt)).
  * `:core-agent`: Protocol-agnostic agent capability contract, rate-limit/backpressure controller (`BackpressureController`), and NDJSON-RPC 2.0 `McpProtocolAdapter` (`core/agent`).
* **Vertical Feature Modules (`:feature-*`)**:
  * `:feature-feed`, `:feature-details`, `:feature-favorites`, `:feature-search`, `:feature-collections`, `:feature-profile` each own their API clients, repositories/storage integrations, Metro `@BindingContainer` modules, ViewModels, feature-local models (`PhotoStats`, `UserStats`), and `commonTest` suites (`:feature-details` also encapsulates [`CacheControlTtlResolver`](../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/CacheControlTtlResolver.kt) and [`TtlLruCache`](../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/TtlLruCache.kt) inside `PhotoDetailsModule`).
* **Umbrella Module (`:shared`)**:
  * [`shared/build.gradle.kts`](../shared/build.gradle.kts) exports per-module Swift packages (`Shared`, `CoreModel`, `CoreMvi`, `FeatureFeed`, `FeatureDetails`, `FeatureFavorites`, `FeatureSearch`, `FeatureCollections`, `FeatureProfile`) via Kotlin Swift Export (`embedSwiftExportForXcode`) for `iosArm64`, `iosSimulatorArm64`, and `macosArm64`, while marking `:core-network`, `:core-database`, `:core-agent`, `ktor-client-core`, `androidx.lifecycle.viewmodel`, and `kotlinx-serialization-core` as `SwiftExportVisibility.HIDDEN` to hide internal Room/Ktor/Lifecycle/Serialization types.
* **Lite Widget Module (`:shared-widget`)**:
  * [`shared-widget/build.gradle.kts`](../shared-widget/build.gradle.kts) depends solely on `:core-model` (`api`), `:core-network` (`implementation`), `kotlinx-coroutines-core`, and `kotlinx-serialization-json` (never `:core-database`, `:core-mvi`, `:shared`, or `:feature-*`), exporting `WidgetShared` and `CoreModel` via Swift Export (`embedSwiftExportForXcode`) for `iosArm64`, `iosSimulatorArm64`, and `macosArm64` (with `DailyPhotoCoordinator` and `WidgetScope` `internal`, `WidgetMetroHelper` flattened at the `WidgetShared` root, and `:core-network` + `kotlinx-serialization-core` `SwiftExportVisibility.HIDDEN`).
* **UI Shell Layering (Specs 96–97)**:
  * Android physically isolates `:android-core-ui` (`android/core-ui`, depending solely on `:core-model`) and `:android-feature-details` (`android/feature-details`, isolating `play-services-maps`, `maps-compose`, and `R.raw.map_style_dark`) via flat project mappings in `settings.gradle.kts`, while `:androidApp` guards its remaining 5 feature packages via [`UiPackageBoundaryTest.kt`](../androidApp/src/test/java/com/example/imagefeed/android/UiPackageBoundaryTest.kt). `iosApp/iosApp` (`App`/`Navigation` → `Features/*` → `DesignSystem`) enforces acyclic one-way folder boundaries.

---

## 2. Compile-Time Dependency Injection (Metro)

* **Root Graph**: [`ApplicationGraph`](../shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt) uses `@DependencyGraph(scope = AppScope::class, bindingContainers = [...])` combining `AppModule` with `DatabaseModule`, `FeedModule`, `PhotoDetailsModule`, `SearchModule`, `CollectionsModule`, and `ProfileModule`.
* **Isolated Widget Graph**: [`WidgetGraph`](../shared-widget/src/commonMain/kotlin/com/example/imagefeed/widget/di/WidgetMetro.kt) (`@SingleIn(WidgetScope::class)`) wires `WidgetModule` (`HttpClient`, `KtorRandomPhotoApi`, `TimeSource.Monotonic`, `DailyPhotoCoordinator`) behind `WidgetMetroHelper` without pulling Room or feature modules into widget targets.
* **Isolated Agent Graph (`AgentGraph`)**: [`AgentGraph`](../shared/src/commonMain/kotlin/com/example/imagefeed/agent/AgentMetro.kt) (`@SingleIn(AgentScope::class)`) is lazily instantiated by [`McpServerBridge`](../shared/src/commonMain/kotlin/com/example/imagefeed/agent/McpServerBridge.kt) with `() -> Repository` providers for all 17 MCP tools and 6 resources, avoiding `ApplicationGraph`, `MviViewModel`, or `NavigationPreviewCache` startup.
* **Singleton Scoping**: Core `HttpClient`, `PhotoDownloadTracker`, `FavoritesRepository`, `NavigationPreviewCache` (`maxEntries = 16`, accessed via `MetroHelper` preview seed/read helpers), and feature repositories are annotated `@SingleIn(AppScope::class)` using [`AppScope`](../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/di/AppScope.kt) (hidden from Swift via `SwiftExportVisibility.HIDDEN` on `:core-network`).
* **Factory & Direct ViewModel Provision**: Unparameterized ViewModels (`FeedViewModel`, `FavoritesViewModel`, `UnifiedSearchViewModel`, `CollectionsFeedViewModel`) use `@Inject`. Parameterized ViewModels (`PhotoDetailsViewModel`, `CollectionDetailViewModel`, `UserProfileViewModel`, and `RandomPhotoViewModel` with `@Assisted autoFetchOnInit: Boolean = true`) use `@AssistedInject` with `@AssistedFactory` exposed through `MetroHelper` (`MetroHelper.getRandomPhotoViewModel()` defaults `autoFetchOnInit = true`, while `getRandomPhotoViewModel(autoFetchOnInit: Boolean)` exposes explicit control). Direct repository accessors (`MetroHelper.getFeedRepository()`) are retired; Android [`MainActivity`](../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt) routes shake and randomize triggers strictly through `RandomPhotoViewModel` (`autoFetchOnInit = false`), seeding `NavigationPreviewCache` on `RandomPhotoEffect.PhotoFetched` and mapping `RandomPhotoEffect.FetchFailed` into an M3 `SnackbarHost`.

---

## 3. Shared MVI / UDF & Coroutine Lifecycle

* **Base Class**: [`MviViewModel<S : UiState, I : UiIntent, E : UiEffect>`](../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt) extends `androidx.lifecycle.ViewModel`.
* **Streams & Primitives**:
  * `state: StateFlow<S>` and `effects: Flow<E>` (backed by `Channel<E>(Channel.BUFFERED)` for one-off navigation/haptic/toast events).
  * `dispatch(intent: I)` processes all UI events and mutates state atomically via `updateState { ... }` or `updateStateIf<reified T : S> { ... }` (backed by `@PublishedApi internal updateStateRaw`). Never use `updateStateIf` for orthogonal reactive streams (e.g., `PhotoDetailsViewModel.observeFavoriteStatus()`) that must still apply outside a specific branch, and never add a nullable `currentStateAs<T>(): T?` helper (inspect branches via `when (val s = state.value)` or `updateStateIf<T>`).
  * [`PaginationState`](../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/PaginationState.kt) (`Idle | Loading | EndReached`) is a non-generic sealed interface in `:core-mvi` (zero `:core-model` dependency); transient pagination errors stay on `UiEffect` and reset pagination to `Idle`.
* **Lifecycle & Deterministic Teardown**:
  * All async coroutines launch in `viewModelScope` and rethrow `CancellationException` cleanly.
  * **Android**: Navigation 3 entries in [`NavigationSections.kt`](../androidApp/src/main/java/com/example/imagefeed/android/navigation/NavigationSections.kt) and [`MainActivity.kt`](../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt) own all `MetroHelper` ViewModel factory and preview-seeding calls, scoping ViewModels via `viewModel(key = ...) { MetroHelper.get...() }` inside `rememberViewModelStoreNavEntryDecorator()`. Feature screens under `features/**` have zero `MetroHelper` references.
  * **Apple (`iosApp` / `macosApp`)**: [`AppDependencies.swift`](../iosApp/iosApp/App/AppDependencies.swift) and [`AppNavigationDestinations.swift`](../iosApp/iosApp/Navigation/AppNavigationDestinations.swift) own all `MetroHelper.shared` factory and preview-seeding calls, injecting factory closures and `@Environment(\.previewSeeder)` into `Features/*` and `DesignSystem/`. Views defer KMP ViewModel instantiation out of `View.init` using lazy `@State` initialization (Spec 68); all 7 Swift wrappers (`FeedViewModel`, `CollectionsFeedViewModel`, `CollectionDetailViewModel`, `FavoritesViewModel`, `SearchViewModel`, `UserProfileViewModel`, `PhotoDetailsViewModel`) conform to `@MainActor @Observable final class`, attaching [`MviObservation.swift`](../iosApp/iosApp/Features/Common/MviObservation.swift) which owns `stateTask`/`effectsTask` (with `cancel()` in `deinit`) wrapping `viewModel.state.asAsyncSequence()` and `viewModel.effects.asAsyncSequence()`, while wrappers apply updates granularly via `setIfChanged` and invoke `viewModel.clear()` in `deinit` (calling `viewModelScope.cancel()`, `_effects.close()`, and `teardown()`).

### UiState Sealed Migration Status (Transitive — 8/8 Complete)

| State | Module | Target Pattern | Current Status |
| :--- | :--- | :--- | :--- |
| [`FavoritesState`](../feature/favorites/src/commonMain/kotlin/com/example/imagefeed/presentation/favorites/FavoritesState.kt) | `:feature-favorites` | Pure Top-Level Sealed (`Loading \| Empty \| Content`) | Sealed (Pure — Wave 1) |
| [`RandomPhotoState`](../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/random/RandomPhotoState.kt) | `:feature-feed` | Pure Top-Level Sealed (`Idle \| Loading \| Loaded \| Error`) | Sealed (Pure — Wave 1) |
| [`CollectionsFeedState`](../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collections/CollectionsFeedState.kt) | `:feature-collections` | Pure Top-Level Sealed (+ `PaginationState`) | Sealed (Pure + `PaginationState` — Wave 2) |
| [`FeedState`](../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt) | `:feature-feed` | Hybrid (shell + sealed `topics` & `feed`) | Sealed (Hybrid — Wave 2) |
| [`PhotoDetailsState`](../feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsState.kt) | `:feature-details` | Hybrid (`isFavorite` shell + sealed `content`/`detailsSync`/`stats`) | Sealed (Hybrid — Wave 3) |
| [`CollectionDetailState`](../feature/collections/src/commonMain/kotlin/com/example/imagefeed/presentation/collection/CollectionDetailState.kt) | `:feature-collections` | Hybrid (shell + sealed `header` & `photos`) | Sealed (Hybrid — Wave 3) |
| [`UserProfileState`](../feature/profile/src/commonMain/kotlin/com/example/imagefeed/presentation/profile/UserProfileState.kt) | `:feature-profile` | Hybrid (sealed profile gate + concrete per-tab sub-states) | Sealed (Hybrid — Wave 4) |
| [`UnifiedSearchState`](../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt) (`SearchState`) | `:feature-search` | Hybrid (persistent chrome shell + concrete per-tab sub-states + non-nullable `SearchFilters` enums) | Sealed (Hybrid — Wave 4) |

* **Active Mid-Migration Rule**: Never introduce generic sealed sub-states (Kotlin 2.5.0 Swift Export erases generic type parameters), and omit redundant `initialValue` in Android `collectAsStateWithLifecycle()` calls on migrated screens.
* **Hybrid Exemplar**: [`FeedState`](../feature/feed/src/commonMain/kotlin/com/example/imagefeed/presentation/feed/FeedState.kt) is the Hybrid exemplar—persistent shell fields (`selectedTopicSlug`) sit alongside sealed sub-states (`TopicsState`, `FeedContentState`), with `isRefreshing` and `pagination` kept inside `Content`.

---

## 4. Apple Swift Interop Invariants

* `iosApp` and `macosApp` targets in [`iosApp/project.yml`](../iosApp/project.yml) share the same `iosApp/iosApp` Swift source tree, invoke [`scripts/xcode-embed-swift-export.sh`](../scripts/xcode-embed-swift-export.sh), and import explicit Swift Export modules (`Shared`, `CoreModel`, `CoreMvi`, `Feature*`, `WidgetShared`) instead of a single umbrella module.
* Sealed hierarchies use nested Swift types and exhaustive `.sealedType()` switches (e.g., `effect.sealedType()`, `error.sealedType()`).
* **Concrete Non-Generic Sealed Export & Native Filter Enums**: Kotlin 2.5.0 Swift Export requires all exported `UiState` and sub-state hierarchies to be concrete, non-generic `sealed interface` types (1–2 nesting levels max); centralize out-of-`rootPackage` sub-state aliases (including `CollectionHeaderState` and `CollectionPhotosState`) in [`KotlinExportAliases.swift`](../iosApp/iosApp/App/KotlinExportAliases.swift) and unpack `.sealedType()` granularly into `@Observable` properties via `setIfChanged`. Kotlin `enum class` filter types on [`SearchFilters`](../feature/search/src/commonMain/kotlin/com/example/imagefeed/presentation/search/SearchState.kt) (`SearchColorFilter`, `SearchOrientationFilter`, `SearchOrderBy`) export as native Swift `enum`s conforming to `CaseIterable`, `Equatable`, and `Hashable` (requiring zero `KotlinExportAliases.swift` entries).
* **`descriptionText` & Centralized Package Aliases**: `Photo`, `PhotoCollection`, `CollectionSummary`, and `Topic` expose `val descriptionText: String? get() = description` because Swift Export drops `val description: String?` on `NSObject`-backed classes. Remaining `ExportedKotlinPackages.*` aliases are centralized in [`KotlinExportAliases.swift`](../iosApp/iosApp/App/KotlinExportAliases.swift), while the 5 `:feature-*` `@BindingContainer` modules retain `@HiddenFromObjC`.
* **Headless `--mcp` Entry**: [`AppleAppEntryPoint.main()`](../iosApp/iosApp/App/iOSApp.swift) intercepts `--mcp` before SwiftUI/UIKit/AppKit initialization, isolates `STDOUT_FILENO` via [`PosixStdioTransport`](../iosApp/iosApp/MCP/PosixStdioTransport.swift) (`dup`/`dup2` + `FD_CLOEXEC`, `Darwin.poll()` + wakeup self-pipe, 1 MiB line cap), and runs [`McpHeadlessRunner`](../iosApp/iosApp/MCP/McpHeadlessRunner.swift) against `McpServerBridge.shared.run(transport:)` (invoked via `./scripts/mcp-server.sh macos` or `ios-sim`).
* Kotlin declarations invoked only from Swift require `@Suppress("unused") // Invoked on Swift code`.

---

## 5. Build Infrastructure (`build-logic` Convention Plugins)

* **Included Build**: [`build-logic/convention`](../build-logic/convention/build.gradle.kts) is included via `pluginManagement.includeBuild("build-logic")` in [`settings.gradle.kts`](../settings.gradle.kts) (which maps flat logical names `:core-*` and `:feature-*` via `.projectDir` to avoid empty intermediate projects) and shares [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) through [`build-logic/settings.gradle.kts`](../build-logic/settings.gradle.kts). Both settings files use repository `content { }` filtering (`google()`, `gradlePluginPortal()`, `mavenCentral()`). `:convention` compiles with `java-gradle-plugin` + `kotlin.jvm` pinned via `java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }` and `kotlin { jvmToolchain(21) }` (required by Metro in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml)) without `kotlin-dsl`.
* **Single-Classloader Contract**: External plugin artifacts are declared `compileOnly(...)` in `build-logic:convention`, while root [`build.gradle.kts`](../build.gradle.kts) retains `apply false` plugin declarations (and zero `subprojects {}` blocks) so all subprojects in [`settings.gradle.kts`](../settings.gradle.kts) resolve AGP, KGP, and third-party Gradle plugins through one shared root classloader.
* **Convention Plugins**:
  * `imagefeed.quality` ([`QualityConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/QualityConventionPlugin.kt)): Applies and configures `ktlint` and `detekt` strictly on concrete modules.
  * `imagefeed.kmp.library` ([`KmpLibraryConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/KmpLibraryConventionPlugin.kt)): Applies KMP, AGP KMP Library, and `imagefeed.quality`, configures `jvmToolchain(17)`, `"android"` target (`compileSdk`, `minSdk`, `withHostTest {}`), `iosArm64()`, `iosSimulatorArm64()`, and `macosArm64()`.
  * `imagefeed.kmp.feature` ([`KmpFeatureConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/KmpFeatureConventionPlugin.kt)): Applies `imagefeed.kmp.library`, `org.jetbrains.kotlin.plugin.serialization`, and `imagefeed.metro`, and wires shared `commonMain` (`:core-model`, `:core-mvi`, `:core-network`, `androidx-lifecycle-viewmodel`, `kotlinx-coroutines-core`, `bundles.ktor-common`, `kotlin-serialization-json`) and `commonTest` (`kotlin("test")`, `kotlinx-coroutines-test`, `ktor-client-mock`) dependencies across all six `:feature-*` modules.
  * `imagefeed.metro` ([`MetroConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/MetroConventionPlugin.kt)): Applies `dev.zacsweers.metro` with `enabled = true`, `debug = false`.
  * `imagefeed.android.application` ([`AndroidApplicationConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidApplicationConventionPlugin.kt)): Applies `com.android.application` and `imagefeed.quality` with catalog SDKs, Java `17` `compileOptions`, and `jvmToolchain(17)`.
  * `imagefeed.android.compose.library` ([`AndroidComposeLibraryConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidComposeLibraryConventionPlugin.kt)): Applies `com.android.library`, `org.jetbrains.kotlin.plugin.compose`, and `imagefeed.quality` with catalog SDKs, Compose enabled, Java `17` `compileOptions`, and `jvmToolchain(17)`.
  * `imagefeed.android.test` ([`AndroidTestConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidTestConventionPlugin.kt)): Applies `com.android.test` and `imagefeed.quality` with catalog SDKs and `jvmToolchain(17)`.
* **Lazy `local.properties` & `BuildKonfig` Generation**: [`AndroidSdkConfig.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt) exposes `Project.localPropertyProvider(key)` backed by `providers.fileContents(isolated.rootProject.projectDirectory.file("local.properties"))` with `.orElse("")` fallback, wired lazily into `androidApp`'s `androidComponents { onVariants { ... } }` `manifestPlaceholders` and `:core-network`'s cacheable [`GenerateBuildKonfigTask`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/GenerateBuildKonfigTask.kt) without configuration-time `.get()` / `.orNull`.
* **TestKit Verification**: [`ConventionPluginsTest.kt`](../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) validates all registered convention plugins, configuration-cache reuse, and lazy `local.properties` wiring via `./gradlew -p build-logic :convention:test`.
* **Isolated Projects Status**: Verified passing on KSP `2.3.15` (`./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true` succeeds across all subprojects in [`settings.gradle.kts`](../settings.gradle.kts)); `org.gradle.unsafe.isolated-projects=true` remains opt-in rather than default in [`gradle.properties`](../gradle.properties).
