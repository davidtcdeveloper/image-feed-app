# 124 — Core MVI Sealed State Foundation & Interop Guardrails

* **Status:** Implemented (Final)
* **Parent Research:** [`uistate_sealed_class_migration.md`](../researches/uistate_sealed_class_migration.md)
* **Wave:** 0 (Sequential)
* **Depends On:** None
* **Disjoint Ownership:** `core/mvi/**`, `wiki/architecture-and-modules.md`, `.agents/skills/kmp-architecture/SKILL.md`, `.agents/skills/kmp-testing/SKILL.md`

## Overview / Problem
All 8 production `UiState` subclasses across the 6 `:feature-*` modules are currently flat `data class` bags of nullables and booleans (13 top-level nullables + 2 nested `SearchFilters` nullables, 25 booleans, and 6 verified live ViewModel deadlocks/races). Before migrating any feature state to Selective / Hybrid sealed modeling (locked in [`uistate_sealed_class_migration.md`](../researches/uistate_sealed_class_migration.md)), `:core-mvi` needs two reusable, Swift Export–safe primitives—`PaginationState` and `MviViewModel.updateStateIf<reified T : S>`—paired with living architecture and testing rules so every subsequent wave follows the same non-generic Swift Export and non-nullability invariants.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Non-generic `PaginationState` + `updateStateIf<T>` via `@PublishedApi internal updateStateRaw`** | Keep `:core-mvi` decoupled from `:core-model`, export `PaginationState` cleanly in `CoreMvi`, avoid nullable `currentStateAs<T>(): T?` | **Selected** *(satisfies `AGENTS.md` Invariant 3 & Kotlin 2.5.0 Swift Export non-generic rule)* |
| **B. Generic `PaginationState<out E>` + nullable `currentStateAs<T>(): T?`** | Parameterize pagination errors inside `:core-mvi` and expose a nullable branch-cast helper | Rejected *(Kotlin 2.5.0 Swift Export erases generic type parameters; `T?` violates `AGENTS.md` Invariant 3)* |

## Architecture / Workstreams
1. **Shared `:core-mvi` Sealed Primitives (`core/mvi`)**:
   * Create `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/PaginationState.kt` in package `com.example.imagefeed.presentation.mvi` (`:core-mvi`'s Swift Export `rootPackage`, so it exports directly under `CoreMvi` with zero `KotlinExportAliases.swift` changes):
     ```kotlin
     sealed interface PaginationState {
         data object Idle : PaginationState
         data object Loading : PaginationState
         data object EndReached : PaginationState
     }
     ```
     Transient pagination errors stay on `UiEffect` toasts/snackbars and reset `pagination` to `Idle` so scroll-to-bottom retries cleanly without introducing a `:core-mvi -> :core-model` dependency.
   * Update [`MviViewModel.kt`](../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt) with zero breaking signature changes:
     * Add `@PublishedApi internal fun updateStateRaw(transform: (S) -> S) { _state.update(transform) }` (required because Kotlin forbids `protected inline` functions from referencing `private _state` or non-inline `protected updateState` across Gradle modules).
     * Add `protected inline fun <reified T : S> updateStateIf(crossinline transform: (T) -> S) { updateStateRaw { current -> if (current is T) transform(current) else current } }`.
     * Do **not** add a nullable `currentStateAs<T>(): T?` helper; ViewModels inspect branches via `when (val s = state.value)` or `updateStateIf<T>`.
     * Document the silent-drop guardrail in KDoc: never use `updateStateIf` for orthogonal reactive streams (such as `PhotoDetailsViewModel.observeFavoriteStatus()`) that must still apply outside a specific branch.
2. **Unit Test Coverage (`core/mvi/src/commonTest`)**:
   * Keep existing `TestState` tests in [`MviViewModelTest.kt`](../../core/mvi/src/commonTest/kotlin/com/example/imagefeed/presentation/mvi/MviViewModelTest.kt) untouched and green.
   * Append 2–3 unit tests using a sealed test state verifying:
     * Sealed branch transitions via `updateState` preserve `StateFlow` structural conflation (`data object` / `data class`).
     * `updateStateIf<T>` transforms state when the current state matches `T`.
     * `updateStateIf<T>` is a no-op when the current state does not match `T`.
3. **Transitive Architecture State (`0/8` Sealed; `8/8` Flat) & Paired Living Doc/Skill Sync**:
   * **Transitive State**: `:core-mvi` exports `PaginationState` and `updateStateIf<T>` while all 8 production `UiState` classes remain flat pending Waves 1–4 (`125`–`128`).
   * Update [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md):
     * In `## 3. Shared MVI / UDF & Coroutine Lifecycle`: document `PaginationState` and `updateStateIf<reified T : S>` (including the orthogonal-stream warning and prohibition on nullable `currentStateAs`), fix existing doc drift by noting [`MviObservation.swift`](../../iosApp/iosApp/Features/Common/MviObservation.swift) owns `stateTask`/`effectsTask` and `setIfChanged`, and add the temporary subsection `### UiState Sealed Migration Status (Transitive — 0/8 Complete)` with an 8-row status table (`State | Module | Target Pattern | Current Status`, all 8 `Flat (Pending Wave 1–4)`) plus the active mid-migration rule forbidding generic sealed sub-states and redundant Android `initialValue`.
     * In `## 4. Apple Swift Interop Invariants`: add 1 bullet codifying Kotlin 2.5.0 Swift Export's concrete non-generic `sealed interface` rule (1–2 nesting levels max), centralized `KotlinExportAliases.swift` for out-of-`rootPackage` sub-states, and granular `@Observable` unpacking via `setIfChanged`.
   * Update [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md) (lean imperative bullets only, zero templates/inventories): concrete non-generic `sealed interface` + `data object`/`data class`, `updateStateIf<T>` only for gated branch updates (never orthogonal streams; no nullable `currentStateAs`), omit redundant `initialValue` on Android `collectAsStateWithLifecycle()`, unpack `.sealedType()` via `setIfChanged` on Apple, and reference `wiki/architecture-and-modules.md` for transitional per-screen status. Note that [`RepositoryHarnessInvariantsTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/RepositoryHarnessInvariantsTest.kt) forbids structural `@Suppress("LargeClass"|"LongMethod"|"TooManyFunctions")` workarounds outside its allowlist—keep ViewModel reducers cleanly decomposed in Waves 1–4.
   * Update [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md): add 1 concise bullet requiring sealed branch assertions (`assertIs<...>` / exhaustive `when`) and `updateStateIf` branch-guard coverage on migrated screens, pointing to `wiki/architecture-and-modules.md` for transitional status.
   * Keep [`AGENTS.md`](../../AGENTS.md) untouched (< 75 lines).

## Target Files
* `core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/PaginationState.kt` *(new)*
* [`core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt`](../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt)
* [`core/mvi/src/commonTest/kotlin/com/example/imagefeed/presentation/mvi/MviViewModelTest.kt`](../../core/mvi/src/commonTest/kotlin/com/example/imagefeed/presentation/mvi/MviViewModelTest.kt)
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)
* [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md)
* [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md)

## Wiki Impact
Updates [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (`## 3` with `PaginationState`, `updateStateIf`, `MviObservation.swift` drift fix, and `0/8` transitive migration status table; `## 4` with concrete non-generic Swift Export rule).

## Skill Impact
Updates [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md) and [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md) with lean imperative bullets only (strictly honoring `AGENTS.md` Skill Anti-Bloat Policy).

## Acceptance Criteria
- [x] `PaginationState` (`Idle | Loading | EndReached`) exists in `:core-mvi` with zero `:core-model` dependency and exports cleanly under `CoreMvi` in Swift Export.
- [x] `MviViewModel` exposes `@PublishedApi internal fun updateStateRaw` and `protected inline fun <reified T : S> updateStateIf`, preserves all existing public/protected signatures, and adds no nullable `currentStateAs<T>()` helper.
- [x] `MviViewModelTest` passes all existing tests plus new sealed-transition and `updateStateIf` matching/non-matching branch tests.
- [x] `./gradlew :core-mvi:allTests :androidApp:assembleDebug ktlintCheck detekt detektMetadataCommonMain` passes with zero warnings.
- [x] Both `iosApp` and `macosApp` build and pass `iosAppTests`/`macosAppTests`, and `./scripts/verify.sh swift-export-audit` passes without unexpected leaked modules.
- [x] `wiki/architecture-and-modules.md` reflects the `0/8` transitive status table and updated MVI/Swift Export invariants, both skills remain lean, `AGENTS.md` stays untouched (< 75 lines), and `./scripts/verify.sh docs` passes.

## Verification Plan
* **Shared & Android Build/Lint**: `./gradlew :core-mvi:allTests :androidApp:assembleDebug ktlintCheck detekt detektMetadataCommonMain`
* **Apple Swift Export, Builds & Tests**: `./scripts/verify.sh swift` and `./scripts/verify.sh swift-export-audit` (verifies `PaginationState` export in `CoreMvi` on BOTH `iosApp` and `macosApp` plus `iosAppTests`/`macosAppTests`)
* **Docs Hygiene**: `./scripts/verify.sh docs`

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core-mvi:allTests :androidApp:assembleDebug ktlintCheck detekt detektMetadataCommonMain` — passed (`BUILD SUCCESSFUL in 17s`, exit code 0, 431 tasks).
  * `./scripts/verify.sh swift` — passed (exit code 0; `SwiftFormat` 0/58, `SwiftLint` 0 violations/58, `macosApp` & `iosApp` tests including `UIWindowServerSnapshotUITests` succeeded).
  * `./scripts/verify.sh swift-export-audit` — passed (exit code 0; inspected `CoreMvi.swift` for `macosArm64` and `iosSimulatorArm64` confirming `PaginationState` with `Idle`, `Loading`, `EndReached`, `PaginationState_SealedType`, `sealedType()`).
  * `./scripts/verify.sh docs` — passed (`AGENTS.md=62 lines`).
* **Unverified / Gaps**: None.
