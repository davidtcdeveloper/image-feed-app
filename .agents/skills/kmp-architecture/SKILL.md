---
name: kmp-architecture
description: >-
  Architectural boundaries, Shared MVI / UDF pattern, Metro compile-time DI,
  and coroutine lifecycle management across Kotlin Multiplatform and platform UI shells.
  Use when adding or refactoring business logic, ViewModels, dependency injection,
  or coroutine scopes.
---

# Kotlin Multiplatform Architecture & Lifecycle

## 1. Module Boundaries & Swift Interop

- Business logic, domain models, networking, persistence, and MVI presentation live in shared Kotlin (`:core-*`, `:feature-*`, `:shared` umbrella; see [`wiki/architecture-and-modules.md`](../../../wiki/architecture-and-modules.md) for module topology).
- `:shared` exports `Shared`, `CoreModel`, `CoreMvi`, and `Feature*` Swift Export modules to Apple while marking `:core-network`, `:core-database`, `:core-agent`, `ktor-client-core`, `androidx.lifecycle.viewmodel`, and `kotlinx-serialization-core` as `SwiftExportVisibility.HIDDEN` (and keeping `implementation`-scoped internals hidden).
- `androidApp`, `iosApp`, and `macosApp` remain thin declarative shells; never duplicate data parsing or pagination logic in platform UI.
- **Non-Nullable Shared APIs**: Avoid nullable parameters and `T?` return types in new Kotlin/Swift APIs; model optionality with sealed input/result types (e.g., [`DailyPhotoResult.kt`](../../../shared-widget/src/commonMain/kotlin/com/example/imagefeed/widget/DailyPhotoResult.kt)) so Swift/ObjC interop avoids optional unwrapping and invalid half-populated states.
- **Cross-Language Auditing**: Before removing or renaming shared declarations, search both Kotlin (`androidApp/`, `core/`, `feature/`, `shared/`) and Swift (`iosApp/`), and annotate Swift-only declarations with:
  ```kotlin
  @Suppress("unused") // Invoked on Swift code
  ```

## 2. Shared MVI / UDF & Coroutine Lifecycle

All presentation extends [`MviViewModel`](../../../core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt) (`androidx.lifecycle.ViewModel`):
- **State / Intent / Effect**: Immutable `UiState` (`state: StateFlow<S>`), `UiIntent` dispatched via `viewModel.dispatch(intent)`, and buffered `UiEffect` (`effects: Flow<E>`).
- **Lifecycle**: Launch all async work in `viewModelScope` (rethrow `CancellationException` cleanly). Android clears via `onCleared()` under Compose `viewModel(key = ...)`; Swift wrappers cancel `Task` observers and invoke `viewModel.clear()` in `deinit`.

## 3. Compile-Time Dependency Injection (Metro)

DI uses **Metro** (`dev.zacsweers.metro`) exclusively—never use Koin or reflection-based DI:
- Root graph: `@DependencyGraph interface ApplicationGraph` in [`Metro.kt`](../../../shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt), accessed via `MetroHelper.graph` (`@SingleIn(AppScope::class)` for app singletons such as `HttpClient`, `FavoritesRepository`, `NavigationPreviewCache`).
- **Unparameterized ViewModels**: `@Inject constructor(...)` exposed directly on `ApplicationGraph`.
- **Parameterized ViewModels**: `@AssistedInject` + `@Assisted` params with `@AssistedFactory` exposed on `ApplicationGraph`.

## 4. Platform Integration Rules

- **Android**: Scope ViewModels via `viewModel(key = ...) { MetroHelper.get...() }` in Navigation 3 entries, observe with `collectAsStateWithLifecycle()`, and collect effects in `LaunchedEffect`.
- **Apple (`iosApp` & `macosApp`)**: Observe `state.asAsyncSequence()` / `effects.asAsyncSequence()` inside `@MainActor @Observable final class` wrappers, deferring KMP ViewModel allocation out of `View.init` and calling `viewModel.clear()` in `deinit`.
