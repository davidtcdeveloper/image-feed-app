# Objective-C Export to Kotlin Swift Export Migration Plan

* **Status:** Completed
* **Date:** 2026-12-10
* **Source:** Kotlin Swift Export Migration Guide (`https://kotlinlang.org/docs/native-swift-export-migration-guide.html`)
* **Target Platforms:** iOS (`17.0` → `18.0+`, `iosApp` & `iosAppWidgetExtension`), macOS (`14.0` → `15.0+`, `macosApp` & `macosAppWidgetExtension`); Android (`minSdk 29`, `targetSdk 37`, `androidApp`) unaffected at runtime but verified for Kotlin `2.5.0+` toolchain parity
* **Scope:** [`gradle/libs.versions.toml`](../../../gradle/libs.versions.toml), [`gradle.properties`](../../../gradle.properties), [`shared/build.gradle.kts`](../../../shared/build.gradle.kts), [`shared-widget/build.gradle.kts`](../../../shared-widget/build.gradle.kts), [`core/mvi/**`](../../../core/mvi/build.gradle.kts), DI modules with `@HiddenFromObjC`, [`iosApp/project.yml`](../../../iosApp/project.yml), `iosApp/WidgetExtension/**`, `iosApp/iosApp/**`, `iosApp/iosAppTests/**`, [`wiki/architecture-and-modules.md`](../../../wiki/architecture-and-modules.md), [`.agents/skills/verification-and-linting/SKILL.md`](../../../.agents/skills/verification-and-linting/SKILL.md)
* **Child Specs:**
  * [`111_kotlin_2_5_toolchain_and_apple_deployment_targets.md`](../../archive/111_kotlin_2_5_toolchain_and_apple_deployment_targets.md) (Wave 1, `Implemented (Final)`)
  * [`112_shared_widget_swift_export_pilot.md`](../../archive/112_shared_widget_swift_export_pilot.md) (Wave 2, `Implemented (Final)`)
  * [`113_shared_swift_export_and_callsite_migration.md`](../../archive/113_shared_swift_export_and_callsite_migration.md) (Wave 3, `Implemented (Final)`)
  * [`114_swift_async_sequence_and_interop_cleanup.md`](../../archive/114_swift_async_sequence_and_interop_cleanup.md) (Wave 4, `Implemented (Final)`)

---

## 1. Executive Summary & Readiness Verdict

Migrating this KMP project from legacy Objective-C static framework exports (`shared.framework` and `WidgetShared.framework`) to Kotlin **Swift Export** (Beta in Kotlin `2.5.0+`) is **feasible and structurally well-aligned** with the existing repository layout.

### Why the Codebase Is Well-Positioned
* **Zero CocoaPods & Direct XcodeGen Integration:** [`iosApp/project.yml`](../../../iosApp/project.yml) drives all 7 Apple targets via `preBuildScripts` invoking Gradle directly, making the switch from `:embedAndSignAppleFrameworkForXcode` to `:embedSwiftExportForXcode` mechanical.
* **Clean Target Isolation:** App targets (`iosApp`, `macosApp`, `iosAppTests`, `macosAppTests`) import only `shared` (33 Swift files), while widget extensions (`iosAppWidgetExtension`, `macosAppWidgetExtension`) import only `WidgetShared` (3 Swift files). `DailyPhotoTimelineSupport.swift` compiled into tests does not import `WidgetShared`. Because zero Xcode targets link both frameworks, `:shared-widget` can migrate independently as a low-risk pilot without risking duplicate Kotlin runtimes.
* **Zero Swift Implementations of Kotlin Interfaces:** Auditing `iosApp/iosApp/` and `iosApp/WidgetExtension/` confirms zero Swift classes conform to Kotlin interfaces (no `KotlinBase` subclassing migration needed).

### Primary Blockers & Highest Risk
* **Toolchain & Deployment Target Prerequisites:** [`gradle/libs.versions.toml`](../../../gradle/libs.versions.toml#L9) pins Kotlin `2.4.21`, and [`iosApp/project.yml`](../../../iosApp/project.yml#L11) pins iOS `17.0` and macOS `14.0`. Swift Export requires Kotlin `2.5.0+`, Xcode `16+` (local environment already runs Xcode `27.2` and XcodeGen `2.49.0`), iOS `18.0+`, and macOS `15.0+`.
* **Highest Architectural Risk (`MviViewModel<S, I, E>`):** [`MviViewModel.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt#L23-L32) is a generic abstract class extending `androidx.lifecycle.ViewModel()` with `implementation`-scoped `androidx.lifecycle.viewmodel` in [`core/mvi/build.gradle.kts`](../../../core/mvi/build.gradle.kts#L12). Swift Export's Beta handling of generic type parameters (`S`, `I`, `E`) and non-exported superclasses (`androidx.lifecycle.ViewModel`) must be validated immediately after enabling Swift Export on `:shared`.

---

## 2. Step-by-Step Evaluation Against the Current Codebase

| Migration Step / Requirement | Current Codebase State | Readiness & Gap |
| :--- | :--- | :--- |
| **1. Toolchain & OS Requirements** (`Kotlin 2.5.0+`, `Xcode 16+`, `iOS 18+`, `macOS 15+`) | • Kotlin `2.4.21`, Metro `1.6.0`, KSP `2.3.6`, Room `2.8.5`, AGP `9.4.1`, Coroutines `1.11.0`, Detekt `1.23.8` ([`libs.versions.toml`](../../../gradle/libs.versions.toml#L8-L20))<br>• Local Xcode `27.2` & XcodeGen `2.49.0`<br>• Deployment targets: iOS `17.0`, macOS `14.0` ([`project.yml`](../../../iosApp/project.yml)) | **Prerequisite:** Bump Kotlin to `2.5.0+`, verify compiler-plugin compatibility (`metro`, `ksp`, `detekt`), and raise deployment targets to iOS `18.0` / macOS `15.0` across all 7 Apple targets. |
| **2. Xcode Integration Model** (Direct Xcode integration or SwiftPM; no CocoaPods) | Uses **XcodeGen** ([`project.yml`](../../../iosApp/project.yml)) with 4 `preBuildScripts` invoking `embedAndSignAppleFrameworkForXcode` (2 for `:shared`, 2 for `:shared-widget`). Zero CocoaPods. | **Ready:** Direct Xcode integration maps cleanly to `:embedSwiftExportForXcode`. |
| **3. Coexistence & Incremental Migration** (Never link ObjC + Swift export into the same Xcode target) | • `iosApp`, `macosApp`, `iosAppTests`, `macosAppTests` import only `shared` (33 Swift files; [`DailyPhotoTimelineSupport.swift`](../../../iosApp/WidgetExtension/DailyPhotoTimelineSupport.swift) does not import `WidgetShared`).<br>• `iosAppWidgetExtension`, `macosAppWidgetExtension` import only `WidgetShared` (3 Swift files). | **Ideal:** Zero target overlap. `:shared-widget` can pilot Swift Export while `:shared` temporarily remains on ObjC export. |
| **4. Gradle DSL & Multi-Module Export** (`export { swift { ... } }`, `rootPackage`, per-module Swift modules) | • [`shared/build.gradle.kts`](../../../shared/build.gradle.kts#L12-L25) exports 8 sub-modules into one ObjC umbrella `shared`.<br>• [`shared-widget/build.gradle.kts`](../../../shared-widget/build.gradle.kts#L12-L18) exports `:core-model` into `WidgetShared`.<br>• [`gradle.properties`](../../../gradle.properties) has no Swift Export flag. | **Significant change:** Each exported Gradle module becomes an independent Swift module. All 36 Swift files importing `shared` or `WidgetShared` require explicit module imports and `rootPackage` collapse rules to avoid deep package namespaces. |
| **5. Visibility & Transitive Dependencies** (`SwiftExportVisibility.HIDDEN`) | 10 `@kotlin.native.HiddenFromObjC` annotations across DI modules (`DatabaseModule`, `PhotoDetailsModule`, `SearchModule`, `ProfileModule`, `FeedModule`, `CollectionsModule`, `AppModule`, `WidgetModule`) and scopes (`AppScope`, `WidgetScope`). | **Risk:** Public `@BindingContainer` objects (e.g., [`FeedModule.kt`](../../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/di/FeedModule.kt#L14-L28)) are `public` so `:shared` can reference them, and expose `io.ktor.client.HttpClient`. `@HiddenFromObjC` does not suppress Swift Export; hide transitive Ktor/DI/Room deps via `SwiftExportVisibility.HIDDEN`. |
| **6. Generics & Base Classes** (Type erasure on custom generics; superclass visibility) | [`MviViewModel.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt#L23-L32) defines `MviViewModel<S, I, E> : ViewModel()` and [`CommonFlow.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/CommonFlow.kt) defines `CommonFlow<T>`. `androidx-lifecycle-viewmodel` is `implementation`-scoped in [`core/mvi/build.gradle.kts`](../../../core/mvi/build.gradle.kts#L12). | **Highest architectural risk:** Must verify (1) how Swift Export treats the non-exported `androidx.lifecycle.ViewModel` superclass, and (2) whether `state: StateFlow<S>`, `effects: Flow<E>`, and `dispatch(intent: I)` preserve concrete types on subclasses or erase to `UiState`/`UiEffect`/`UiIntent`. |
| **7. Coroutines & Flows** (`suspend` → `async`, `Flow`/`StateFlow` → `AsyncSequence`) | • Widget already uses `try await WidgetMetroHelper.shared.resolveDailyPhoto(...)` ([`DailyPhotoTimelineProvider.swift`](../../../iosApp/WidgetExtension/DailyPhotoTimelineProvider.swift#L78), [`RefreshDailyPhotoIntent.swift`](../../../iosApp/WidgetExtension/RefreshDailyPhotoIntent.swift#L19)).<br>• All 7 app ViewModels use `iosState.watch` / `iosEffects.watch` + `Closeable` + `MainActor.assumeIsolated` (e.g., [`FeedViewModel.swift`](../../../iosApp/iosApp/Features/Feed/FeedViewModel.swift#L55-L91)). | **Major simplification:** Can replace `CommonFlow`/`Closeable` with `@MainActor` `Task` + `for try await ... in viewModel.state.asAsyncSequence()`, cancelling tasks and calling `viewModel.clear()` in `deinit`, then retire `CommonFlow`, `iosState`, and `iosEffects`. |
| **8. Sealed Classes & Interfaces** (`.sealedType()` + proper nesting) | 19 exported sealed hierarchies: `AppError`, `DailyPhotoResult`, `DailyPhotoCache`, `DecodePhotoResult`, and 15 `Intent`/`Effect` sealed interfaces. ObjC flattened names (`FeedIntentSelectTopic`, `FeedEffectShowToast`, `FavoritesEffectShowFavoriteRemovedSnackbar`) are used across Swift ViewModels and [`AppErrorLocalization.swift`](../../../iosApp/iosApp/DesignSystem/AppErrorLocalization.swift). | **Mechanical refactor:** Update flattened names to nested types (`FeedIntent.SelectTopic`, `FeedEffect.ShowToast`) and convert `as?`/`is` + `default:` switches to exhaustive `switch x.sealedType()`. |
| **9. Enums** (Native Swift `enum` + `CaseIterable`) | 2 exported enums: `ProfileTab` ([`UserProfileView.swift`](../../../iosApp/iosApp/Features/Profile/UserProfileView.swift#L302-L389)) and `SearchTab` ([`SearchView.swift`](../../../iosApp/iosApp/Features/Search/SearchView.swift#L333-L345)). | **Clean win:** Remove unreachable `default:` branches; optionally adopt `ProfileTab.allCases`. |
| **10. Primitives, Nullability & Collisions** | • 14 `KotlinInt(int:)` literals (11 in [`UIPreviewFixtures.swift`](../../../iosApp/iosApp/Preview/UIPreviewFixtures.swift), 3 in [`DetachedPhotoDetailTests.swift`](../../../iosApp/iosAppTests/DetachedPhotoDetailTests.swift)).<br>• 6 `Int(truncating:)` / `Double(truncating:)` unboxings (3 in [`UserProfileView.swift`](../../../iosApp/iosApp/Features/Profile/UserProfileView.swift#L379-L383), 3 in [`PhotoInspectorView.swift`](../../../iosApp/iosApp/Features/Details/PhotoInspectorView.swift#L324-L425)).<br>• 5 `description_` workarounds across `PhotoDetailsView`, `PhotoInspectorView`, `CollectionsFeedView`, `CollectionDetailView`, and `AdaptiveLayoutHelperTests`. | **Clean win:** Replace boxed `KotlinInt` / `NSNumber` truncations with native Swift `Int32?` / `Double?`; verify whether `Photo.description` and `PhotoCollection.description` no longer require the `description_` ObjC collision suffix. |
| **11. Swift Implementations of Kotlin Interfaces** (`KotlinBase` subclassing) | None found in `iosApp/` or `WidgetExtension/`. | **No impact.** |

---

## 3. Architectural Trade-Offs & Options Evaluated

### 3.1 Rollout Strategy
| Option | Approach | Pros | Cons / Risks | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **A. Incremental (`:shared-widget` pilot → `:shared`)** | Migrate `:shared-widget` (`WidgetShared`) first; verify both `iosAppWidgetExtension` and `macosAppWidgetExtension`; then migrate `:shared`. | Small blast radius (3 Swift files, 2 Kotlin modules, zero `MviViewModel`/`CommonFlow`); validates XcodeGen `embedSwiftExportForXcode`, `rootPackage`, and `.sealedType()` early. | Brief coexistence window where `:shared` uses ObjC and `:shared-widget` uses Swift Export (safe because targets never share both). | **Recommended** |
| **B. Big-Bang Cutover** | Switch `:shared` and `:shared-widget` simultaneously. | Single Gradle/XcodeGen edit pass. | Couples toolchain, `MviViewModel` generics, multi-module imports, and widget extension errors into one difficult debug surface. | **Rejected** |

### 3.2 Multi-Module Swift Import Shape
| Option | Approach | Pros | Cons / Risks | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **A. Explicit Per-Module Swift Imports** | Configure `rootPackage` per exported module (`Shared`, `CoreModel`, `CoreMvi`, `FeatureFeed`, etc.) and import needed modules in each Swift file. | Idiomatic Swift Export model; preserves vertical feature boundaries already enforced on Android; zero extra Kotlin glue. | Requires updating imports across 36 Swift files and updating 6 `shared.<Name>ViewModel` disambiguations to `Feature<Name>.<Name>ViewModel`. | **Recommended** |
| **B. Umbrella Re-Export Shims** | Maintain `typealias` / `@_exported import` wrappers inside `Shared` to mimic a single `import shared`. | Minimizes import line changes in Swift files. | Re-introduces manual umbrella maintenance and obscures module ownership. | **Rejected** |

### 3.3 Flow Observation Migration (`CommonFlow` → `AsyncSequence`)
| Option | Approach | Pros | Cons / Risks | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **A. Two-Step (Compile Swift Export first, then replace `CommonFlow`)** | First get Swift Export compiling (keeping `CommonFlow` or minimal compatibility bridge if supported), then convert the 7 Swift ViewModels to `asAsyncSequence()` and retire `CommonFlow.kt`. | Isolates Swift Export compilation/mapping changes from Swift concurrency (`Task` / `@MainActor` / `deinit` cancellation) behavior changes. | Touches the 7 Swift ViewModel files in two passes if `CommonFlow` compiles cleanly under Swift Export. | **Recommended** (unless `CommonFlow<T>` fails Swift Export due to generic erasure, in which case migrate directly to `AsyncSequence` in Phase 2) |
| **B. Combined Rewrite** | Replace `CommonFlow` and migrate all 7 ViewModels simultaneously with the `:shared` cutover. | Single touch to ViewModel files. | Harder to bisect if a runtime regression or memory leak appears during visual/unit tests. | **Fallback** (only if `CommonFlow<T>` cannot compile under Swift Export) |

### 3.4 `MviViewModel<S, I, E>` Generic Erasure Contingency
If Swift Export erases `S`, `I`, or `E` on inherited members (`state`, `effects`, `dispatch`) of `MviViewModel<S, I, E>`:
1. **Option 1 (Preferred if erased):** Expose concrete non-generic accessors on each feature ViewModel (or via a thin KMP/Swift helper) so Swift never depends on erased `UiState`/`UiEffect` casts.
2. **Option 2 (If `androidx.lifecycle.ViewModel` superclass blocks export):** Inspect whether hiding `androidx-lifecycle-viewmodel` via `SwiftExportVisibility.HIDDEN` suffices, or introduce a tiny `expect/actual` common base in `:core-mvi` (`ViewModel` on Android, plain class on Apple) while preserving `viewModelScope` and `clear()` semantics.

### 3.5 DI Module & Transitive Dependency Visibility
All 7 feature `@BindingContainer` objects (`FeedModule`, `PhotoDetailsModule`, `Favorites` uses `DatabaseModule`, `SearchModule`, `CollectionsModule`, `ProfileModule`) must remain `public` in Kotlin so `:shared` can wire [`ApplicationGraph`](../../../shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt#L55-L85). Rather than altering Metro graph visibility, configure `SwiftExportVisibility.HIDDEN` in `xcodeIntegration` for `:core-network`, `:core-database`, `ktor-client-core`, and `androidx.lifecycle.viewmodel` (and verify `@HiddenFromObjC` cleanup in Phase 3).

---

## 4. Phased Migration Plan

### Phase 0: Toolchain & Deployment Target Baseline (No Export Switch)
1. Update [`gradle/libs.versions.toml`](../../../gradle/libs.versions.toml):
   * Bump `kotlin` from `2.4.21` → `2.5.0+`.
   * Verify and align `metro`, `ksp`, `room`, `coroutines`, `serialization`, `agp`, and `detekt` with Kotlin `2.5.0+`.
2. Bump Apple deployment targets in [`iosApp/project.yml`](../../../iosApp/project.yml):
   * `iosApp`, `iosAppTests`, `iosAppUITests`, `iosAppWidgetExtension`: `"17.0"` → `"18.0"`.
   * `macosApp`, `macosAppTests`, `macosAppWidgetExtension`: `"14.0"` → `"15.0"`.
   * Regenerate Xcode project via `./scripts/ui-snapshot.sh xcodegen`.
3. **Gate:** Run `./gradlew check`, `./gradlew -p build-logic :convention:test`, and `xcodebuild` for `iosApp` and `macosApp` (including widget extensions) to establish a green Kotlin `2.5.0+` baseline before flipping Swift Export.

### Phase 1: Pilot Migration — `:shared-widget` (`WidgetShared`)
1. Enable `kotlin.experimental.swift-export.enabled=true` in [`gradle.properties`](../../../gradle.properties).
2. Update [`shared-widget/build.gradle.kts`](../../../shared-widget/build.gradle.kts):
   * Replace `binaries.framework { baseName = "WidgetShared" ... }` with `export { swift { ... } }` (`moduleName = "WidgetShared"`, `rootPackage = "com.example.imagefeed.widget"`).
   * Configure `:core-model` (`moduleName = "CoreModel"`, `rootPackage = "com.example.imagefeed.model"`) and hide transitive `:core-network` / Ktor dependencies with `SwiftExportVisibility.HIDDEN`.
3. Update `iosAppWidgetExtension` and `macosAppWidgetExtension` `preBuildScripts` in [`iosApp/project.yml`](../../../iosApp/project.yml#L238-L332) from `:shared-widget:embedAndSignAppleFrameworkForXcode` → `:shared-widget:embedSwiftExportForXcode`, then regenerate with `xcodegen`.
4. Update the 3 WidgetExtension Swift files ([`DailyPhotoTimelineProvider.swift`](../../../iosApp/WidgetExtension/DailyPhotoTimelineProvider.swift), [`DailyPhotoWidget.swift`](../../../iosApp/WidgetExtension/DailyPhotoWidget.swift), [`RefreshDailyPhotoIntent.swift`](../../../iosApp/WidgetExtension/RefreshDailyPhotoIntent.swift)):
   * Import `CoreModel` alongside `WidgetShared`.
   * Replace `as? DailyPhotoResult.Success`, `as? DailyPhotoResult.Error`, and `as? DecodePhotoResult.Success` with exhaustive `switch ...sealedType()`.
   * Verify `DailyPhotoCache.Empty.shared` and `try await WidgetMetroHelper.shared.resolveDailyPhoto(...)`.
5. **Gate:** Build and test `iosApp` (with `iosAppWidgetExtension`) and `macosApp` (with `macosAppWidgetExtension`), plus `DailyPhotoWidgetSupportTests`.

### Phase 2: Main App Migration — `:shared` + `iosApp` / `macosApp`
1. **Configure Gradle Swift Export** in [`shared/build.gradle.kts`](../../../shared/build.gradle.kts):
   * Replace `binaries.framework { baseName = "shared" ... }` with `export { swift { ... } }` mapping:
     * `:shared` → `Shared` (`rootPackage = "com.example.imagefeed.di"`)
     * `:core-model` → `CoreModel` (`rootPackage = "com.example.imagefeed.model"`)
     * `:core-mvi` → `CoreMvi` (`rootPackage = "com.example.imagefeed.presentation.mvi"`)
     * `:feature-feed` → `FeatureFeed`, `:feature-details` → `FeatureDetails`, `:feature-favorites` → `FeatureFavorites`, `:feature-search` → `FeatureSearch`, `:feature-collections` → `FeatureCollections`, `:feature-profile` → `FeatureProfile` (with matching `rootPackage` prefixes).
   * Configure `SwiftExportVisibility.HIDDEN` for internal/transitive dependencies (`:core-network`, `:core-database`, `ktor-client-core`, `androidx.lifecycle.viewmodel`).
2. **Checkpoint — Inspect Generated Swift Interface for `MviViewModel`:**
   * Run `:shared:embedSwiftExportForXcode` and inspect generated Swift signatures for `MviViewModel`, `CommonFlow`, and a concrete ViewModel (`FeedViewModel`).
   * Apply the chosen Section 3.4 contingency if `S`/`I`/`E` are erased or `ViewModel` superclass leaks.
3. **Update XcodeGen & Build Phases** in [`iosApp/project.yml`](../../../iosApp/project.yml#L46-L209):
   * Switch `iosApp` and `macosApp` `preBuildScripts` from `:shared:embedAndSignAppleFrameworkForXcode` → `:shared:embedSwiftExportForXcode` and run `xcodegen`.
4. **Refactor Swift Call Sites** across the 33 Swift files importing `shared`:
   * **Imports & Disambiguation:** Replace `import shared` with explicit module imports; update `shared.<Name>ViewModel` references in `AppDependencies.swift` and feature files to `Feature<Name>.<Name>ViewModel`.
   * **Sealed Hierarchies:** Convert flattened ObjC names (`FeedIntentSelectTopic`, `FeedEffectShowToast`, etc.) to nested syntax and switch [`AppErrorLocalization.swift`](../../../iosApp/iosApp/DesignSystem/AppErrorLocalization.swift) and all ViewModel `handleEffect` blocks to exhaustive `.sealedType()`.
   * **Enums:** Remove unreachable `default:` branches for `ProfileTab` and `SearchTab`.
   * **Primitives & Collisions:** Remove 14 `KotlinInt(int:)` literals, simplify 6 `Int(truncating:)` / `Double(truncating:)` unboxings to native Swift `Int` / `Double`, and update the 5 `description_` references if Swift Export exposes `description` directly.
5. **Migrate Flow Observation to `AsyncSequence` (7 Swift ViewModels):**
   * Replace `iosState.watch` / `iosEffects.watch` + `Closeable` in `FeedViewModel`, `CollectionsFeedViewModel`, `CollectionDetailViewModel`, `FavoritesViewModel`, `SearchViewModel`, `UserProfileViewModel`, and `PhotoDetailsViewModel` with `@MainActor` `Task` loops over `asAsyncSequence()` (cancelling tasks and calling `viewModel.clear()` in `deinit`).

### Phase 3: Cleanup, Documentation & Full Verification
1. Retire [`CommonFlow.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/CommonFlow.kt), `Closeable`, `iosState`, and `iosEffects` from [`MviViewModel.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt) once all 7 Swift ViewModels use `AsyncSequence`.
2. Audit and remove the 10 `@kotlin.native.HiddenFromObjC` / `@OptIn(ExperimentalObjCRefinement::class)` annotations if superseded by `SwiftExportVisibility.HIDDEN` / `internal` visibility.
3. Update [`wiki/architecture-and-modules.md`](../../../wiki/architecture-and-modules.md) (Sections 1, 3, and 4) and [`.agents/skills/verification-and-linting/SKILL.md`](../../../.agents/skills/verification-and-linting/SKILL.md) (replacing `embedAndSignAppleFrameworkForXcode`, `CommonFlow`, and `description_` notes).
4. Run full cross-platform build, test, lint, and UI visual snapshot verification.

---

## 5. Proposed Child Spec Decomposition (Pending Approval)

> [!NOTE]
> The wave breakdown below is a preview for review. No child specs have been numbered or drafted yet; formal IDs (`108+`) will be assigned via `spec-author` only after this research is marked `Accepted`.

| Wave | Candidate Spec | Scope / Disjoint Ownership | Depends On |
| :---: | :--- | :--- | :--- |
| **1** | **Kotlin 2.5.0+ & Apple Deployment Target Baseline** | [`gradle/libs.versions.toml`](../../../gradle/libs.versions.toml), [`iosApp/project.yml`](../../../iosApp/project.yml) (deployment targets `18.0`/`15.0` only) | — |
| **2** | **`:shared-widget` Swift Export Pilot** | [`gradle.properties`](../../../gradle.properties), [`shared-widget/build.gradle.kts`](../../../shared-widget/build.gradle.kts), [`iosApp/project.yml`](../../../iosApp/project.yml) (widget pre-build scripts), `iosApp/WidgetExtension/**` | Wave 1 |
| **3** | **`:shared` Swift Export & Swift Call-Site Migration** | [`shared/build.gradle.kts`](../../../shared/build.gradle.kts), [`core/mvi/**`](../../../core/mvi/build.gradle.kts) (if generic/superclass adapter needed), [`iosApp/project.yml`](../../../iosApp/project.yml) (app pre-build scripts), `iosApp/iosApp/**`, `iosApp/iosAppTests/**` | Wave 2 |
| **4** | **Native `AsyncSequence` ViewModel Migration & Interop Cleanup** | All 7 `*ViewModel.swift` wrappers, [`CommonFlow.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/CommonFlow.kt) / [`MviViewModel.kt`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt), `@HiddenFromObjC` cleanup, [`wiki/architecture-and-modules.md`](../../../wiki/architecture-and-modules.md), [`.agents/skills/verification-and-linting/SKILL.md`](../../../.agents/skills/verification-and-linting/SKILL.md) | Wave 3 |

*(Note: Wave 3 and Wave 4 may be combined for the 7 ViewModel wrappers if `CommonFlow<T>` does not compile under Swift Export.)*

---

## 6. Risks, Open Questions & Verification Strategy

### Key Risks & Open Questions
* **Plugin Compatibility on Kotlin `2.5.0+`:** Metro `1.6.0`, KSP `2.3.6`, Room `2.8.5`, AGP `9.4.1`, and Detekt `1.23.8` must all resolve and pass together before Swift Export work begins.
* **`MviViewModel<S, I, E>` Generics & `androidx.lifecycle.ViewModel`:** Exact Swift code generated by Kotlin `2.5.0+` for generic abstract base classes and non-exported superclasses must be verified empirically in Phase 2 Step 2.
* **`AsyncSequence` Actor Hopping & Cancellation:** Kotlin `StateFlow`/`Flow` collection runs on Kotlin dispatchers by default; Swift tasks iterating `.asAsyncSequence()` must stay `@MainActor`-isolated, check `Task.isCancelled`, and preserve deterministic `viewModel.clear()` in `deinit` without Swift 6 concurrency warnings.
* **Property Name Collisions (`description`):** Confirm whether `Photo.description` and `PhotoCollection.description` map cleanly to `description` (allowing removal of the 5 `description_` workarounds) without colliding with `CustomStringConvertible` or `KotlinBase`.
* **Xcode Previews (`#Preview`):** Verify `#Preview` blocks in `iosApp` and `WidgetExtension` compile with `import CoreModel` / `import Feature*` and `embedSwiftExportForXcode`.

### Verification Strategy
Every migration wave must pass the repository's cross-platform verification gates:
1. **Shared & Android:** `./gradlew check` and `./gradlew -p build-logic :convention:test`
2. **iOS + WidgetKit:** `xcodegen generate --spec iosApp/project.yml` + `xcodebuild` build & unit tests for `iosApp` (which embeds `iosAppWidgetExtension`)
3. **macOS + WidgetKit:** `xcodebuild` build & unit tests for `macosApp` (which embeds `macosAppWidgetExtension`)
4. **Visual Review:** Ephemeral snapshot checks via `./scripts/ui-snapshot.sh` per [`.agents/skills/ui-visual-review/SKILL.md`](../../../.agents/skills/ui-visual-review/SKILL.md)
