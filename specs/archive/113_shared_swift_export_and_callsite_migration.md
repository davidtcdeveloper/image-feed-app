# 113 — `:shared` Swift Export & Swift Call-Site Migration (`iosApp`, `macosApp`)

* **Status:** Implemented (Final)
* **Parent Research:** [`swift_export_migration_plan.md`](../researches/swift_export_migration_plan.md)
* **Wave:** 3
* **Depends On:** `112`
* **Disjoint Ownership:** `shared/build.gradle.kts`, `core/mvi/**` *(only if `MviViewModel<S, I, E>` generic/superclass adapter is needed)*, `iosApp/project.yml` *(app `preBuildScripts` only)*, `iosApp/iosApp/**`, `iosApp/iosAppTests/**`

## Overview / Problem
After validating Swift Export on `:shared-widget` (Spec `112`), we must migrate the main `:shared` umbrella (8 exported KMP modules, 33+ Swift files in `iosApp/iosApp/` and `iosApp/iosAppTests/`) from ObjC static framework export (`embedAndSignAppleFrameworkForXcode`) to Kotlin Swift Export (`embedSwiftExportForXcode`). Key risks to resolve empirically include `MviViewModel<S, I, E>` generic type preservation and its non-exported `androidx.lifecycle.ViewModel` superclass, plus updating flattened ObjC sealed names, `KotlinInt`/`NSNumber` boxing, and `description_` collision workarounds.

## Options Evaluated
| Option | Approach | Verdict | Rationale |
| :--- | :--- | :---: | :--- |
| **A. Explicit Per-Module Swift Imports** | Configure `rootPackage` per exported module (`Shared`, `CoreModel`, `CoreMvi`, `FeatureFeed`, etc.) and import needed modules in Swift | **Selected** | Idiomatic Swift Export model; preserves vertical feature boundaries; zero umbrella shim maintenance. |
| **B. Umbrella `@_exported import` Shims** | Re-export all modules inside `Shared` to mimic `import shared` | Rejected | Re-introduces manual umbrella maintenance and obscures module ownership. |

## Architecture / Workstreams
1. **Configure Gradle Swift Export (`shared/build.gradle.kts`)**:
   * Replace `binaries.framework { baseName = "shared" ... }` with `export { swift { ... } }` mapping:
     * `:shared` -> `Shared` (`rootPackage = "com.example.imagefeed.di"`)
     * `:core-model` -> `CoreModel` (`rootPackage = "com.example.imagefeed.model"`)
     * `:core-mvi` -> `CoreMvi` (`rootPackage = "com.example.imagefeed.presentation.mvi"`)
     * `:feature-feed` -> `FeatureFeed`, `:feature-details` -> `FeatureDetails`, `:feature-favorites` -> `FeatureFavorites`, `:feature-search` -> `FeatureSearch`, `:feature-collections` -> `FeatureCollections`, `:feature-profile` -> `FeatureProfile` (with matching `rootPackage` prefixes).
     * *(Cross-research note: if `:core-agent` from Spec `108`/`109` is present, keep it `implementation`-scoped and hidden via `SwiftExportVisibility.HIDDEN`, exporting only `McpServerBridge` in `Shared`.)*
   * Configure `SwiftExportVisibility.HIDDEN` for internal/transitive dependencies (`:core-network`, `:core-database`, `ktor-client-core`, `androidx.lifecycle.viewmodel`).
2. **Checkpoint — Validate `MviViewModel<S, I, E>` & `CommonFlow<T>`**:
   * Run `./gradlew :shared:embedSwiftExportForXcode` and inspect the generated Swift interfaces for `MviViewModel`, `CommonFlow`, and `FeedViewModel`.
   * If `S`, `I`, or `E` erase to `UiState`/`UiEffect`/`UiIntent`, expose concrete non-generic accessors on feature ViewModels (or a thin KMP helper).
   * If `androidx.lifecycle.ViewModel` superclass blocks export despite `SwiftExportVisibility.HIDDEN`, introduce a minimal `expect/actual` base in `:core-mvi` (`ViewModel` on Android, plain class on Apple preserving `viewModelScope` and `clear()`).
   * If `CommonFlow<T>` fails Swift Export due to generic erasure, migrate the 7 Swift ViewModels directly to `asAsyncSequence()` in this spec (otherwise defer `AsyncSequence` refactor to Spec `114`).
3. **Update XcodeGen App Build Phases (`iosApp/project.yml`)**:
   * Switch `iosApp` and `macosApp` `preBuildScripts` from `:shared:embedAndSignAppleFrameworkForXcode` to `:shared:embedSwiftExportForXcode` and run `./scripts/ui-snapshot.sh xcodegen`.
4. **Refactor Swift Call Sites (`iosApp/iosApp/**`, `iosApp/iosAppTests/**`)**:
   * Replace `import shared` with explicit module imports (`Shared`, `CoreModel`, `CoreMvi`, `Feature*`) across all app and test Swift files (including `iosApp/iosApp/MCP/**` if Spec `110` has landed).
   * Update `shared.<Name>ViewModel` disambiguations in `AppDependencies.swift` and feature files to `Feature<Name>.<Name>ViewModel`.
   * Convert flattened ObjC sealed names (`FeedIntentSelectTopic`, `FeedEffectShowToast`, etc.) to nested syntax and switch `AppErrorLocalization.swift` and `handleEffect` blocks to exhaustive `.sealedType()`.
   * Remove unreachable `default:` branches for `ProfileTab` and `SearchTab`.
   * Remove 14 `KotlinInt(int:)` literals, simplify 6 `Int(truncating:)` / `Double(truncating:)` unboxings to native Swift `Int32?` / `Double?`, and replace the 5 `description_` workarounds if Swift Export exposes `description` directly.

## Target Files
* `shared/build.gradle.kts`
* `core/mvi/**` *(only if `expect/actual` base or concrete accessors are needed)*
* `iosApp/project.yml` *(app `preBuildScripts` only)*
* `iosApp/iosApp/**` *(33+ Swift files + `#Preview` blocks)*
* `iosApp/iosAppTests/**`

## Wiki Impact
None (consolidated into Spec `114`).

## Skill Impact
None.

## Acceptance Criteria
- [x] `:shared:embedSwiftExportForXcode` succeeds with clean Swift module names (`Shared`, `CoreModel`, `CoreMvi`, `Feature*`) and transitive Ktor/Room/Lifecycle dependencies hidden.
- [x] `MviViewModel<S, I, E>` and all 7 feature ViewModels preserve concrete state/intent/effect ergonomics in Swift.
- [x] All `iosApp/iosApp/**` and `iosApp/iosAppTests/**` files compile and pass with explicit module imports, `.sealedType()` exhaustive switches, native Swift primitives, and zero Swift 6 warnings.
- [x] `iosApp`, `macosApp`, `iosAppTests`, `macosAppTests`, and `./gradlew check` pass; ephemeral UI snapshots verify key screens (`Feed`, `Details`, `Search`, `Profile`) render without regressions.

## Verification Record
### Verified
- `./gradlew allTests ktlintCheck detekt :androidApp:assembleDebug` — `BUILD SUCCESSFUL` (all KMP common/Apple/Android unit tests, ktlint, detekt, and Android debug APK build passed).
- `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO` — passed (`43` tests executed, `0` failures, including `testSwiftExportViewModelStateWatchCastsToConcreteState` and `McpHeadlessTests`).
- `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1B214EFF-707E-4B1C-82C1-998FE6226C59' test -only-testing:iosAppTests CODE_SIGNING_ALLOWED=NO` — passed (`43` tests executed, `0` failures, including `testSwiftExportViewModelStateWatchCastsToConcreteState` and `UIVisualSnapshotTests`).
- `swiftformat --lint iosApp/iosApp iosApp/iosAppTests` — passed (`0/51` files require formatting).
- `swiftlint lint --quiet iosApp/iosApp iosApp/iosAppTests` — passed (`0` errors, `39` pre-existing warnings).
- `./gradlew :androidApp:lintDebug` and `./gradlew check` verified on `main` (`5c33a01`, resolving pre-existing `ISS-015`).

### Unverified / Gaps
- `iosAppUITests` (Mode B window-server UI tests) and interactive live app launch (`iosEffects.watch` runtime emission) were not executed; `iosEffects.watch` concrete casting remains verified by compilation and inspection until Spec `114` (`asAsyncSequence()`).

## Verification Plan
* **Gradle & Android**: `./gradlew check` and `./gradlew :androidApp:assembleDebug`.
* **XcodeGen & Apple Builds/Tests**: `./scripts/ui-snapshot.sh xcodegen`, `xcodebuild` build & test for `iosApp` and `macosApp`.
* **Visual Review**: `./scripts/ui-snapshot.sh` captures on `iosApp` and `macosApp` per `.agents/skills/ui-visual-review/SKILL.md`.
