---
name: kmp-testing
description: >-
  Author, refactor, and execute integration and unit tests in shared KMP commonTest.
  Use when adding tests for MVI ViewModels, state flows, or fake repository interactions.
---

# KMP Shared Testing Strategy

## 1. Philosophy & Boundaries

- Prefer integration/package-level tests driving `MviViewModel` via `viewModel.dispatch(intent)` and asserting emitted `state` and `effects`.
- **Prohibited**: Asserting private implementation details, helper call counts, or intermediate private transitions.
- Shared business/MVI logic is gated by `./gradlew allTests` (which includes `macosArm64Test`); platform UI shells use `android/{core-ui,feature-details}/src/{test,androidTest}`, `androidApp/src/{test,androidTest}`, and snapshot suites in [`ui-visual-review`](../ui-visual-review/SKILL.md).

## 2. Canonical Test Pattern

Follow [`FeedViewModelTest.kt`](../../../feature/feed/src/commonTest/kotlin/com/example/imagefeed/presentation/feed/FeedViewModelTest.kt) rather than duplicating test boilerplate:
- **Dispatcher & Time**: Call `Dispatchers.setMain(testDispatcher)` in `@BeforeTest` / `Dispatchers.resetMain()` in `@AfterTest`, and inject `CoroutineDispatcher` + `TimeSource.WithComparableMarks` into coordinators/pipelines.
- **Isolation & Pipe Safety**: Keep `appleTest`, `iosAppTests`, and `macosAppTests` strictly offline with isolated temp directories, and drain child-process stdout concurrently before awaiting exit in pipe tests.
- **Scheduling**: Advance coroutines deterministically with `advanceUntilIdle()` or `testScheduler.runCurrent()`.
- **Fakes over Mocks**: Use feature-local fake repositories rather than dynamic mocking libraries.
- **Teardown**: Call `viewModel.clear()` to verify in-flight job cancellation without unhandled test exceptions.

## 3. High-Value Coverage & Commands

Prioritize end-to-end ViewModel flows: initial load & non-duplicating pagination, topic/filter switching, pull-to-refresh state & error clearing, network error recovery/retry, search debouncing & multi-facet switching, and `viewModel.clear()` cancellation.
- On migrated screens (see [`wiki/architecture-and-modules.md`](../../../wiki/architecture-and-modules.md) for transitional status), assert sealed branches via `assertIs<...>` / exhaustive `when` and cover `updateStateIf` branch-guard behavior.

```bash
./gradlew allTests                    # Full shared KMP suite (or :feature-<name>:allTests)
./gradlew :shared:macosArm64Test      # Fast Apple Kotlin/Native target test
```
When ViewModel models or contracts change, also verify platform compilation (`:androidApp:assembleDebug`, `:shared:compileKotlinIosSimulatorArm64`).
