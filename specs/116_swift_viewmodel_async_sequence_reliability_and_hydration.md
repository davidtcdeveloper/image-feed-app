# 116 — Swift ViewModel `AsyncSequence` Reliability, Hydration & Test Isolation

* **Status:** Approved
* **Related Archived Research:** [`swift_export_migration_plan.md`](researches/archive/swift_export_migration_plan.md) *(Follow-up to Spec [`114`](archive/114_swift_async_sequence_and_interop_cleanup.md))*
* **Wave:** 1 *(parallel with `115`, `117`)*
* **Depends On:** None
* **Disjoint Ownership:** `iosApp/iosApp/Features/*/*ViewModel.swift`, `iosApp/iosApp/Features/Common/MviObservation.swift` *(new)*, `iosApp/iosAppTests/PlatformNavigationShellTests.swift`

## Overview / Problem
Post-Spec `114` review of the 7 Swift ViewModel wrappers (`FeedViewModel`, `PhotoDetailsViewModel`, `FavoritesViewModel`, `SearchViewModel`, `CollectionsFeedViewModel`, `CollectionDetailViewModel`, `UserProfileViewModel`) and `PlatformNavigationShellTests.swift` revealed three runtime defects, duplicated concurrency boilerplate, and non-isolated tests:
1. **`isShaking` permanent UI lock (`FeedViewModel.fetchRandomPhotoId(completion:)`):** `PhotosFeedView` sets `isShaking = true` and only resets it inside `completion`. If `randomVm.state.asAsyncSequence()` throws (caught silently by `catch {}`), completes without `photo`/`error`, or is cancelled, `completion` is never invoked.
2. **Task-exit leak on deallocation (15 loops across all 7 ViewModels):** `guard let self, let state = rawState as? ... else { continue }` keeps the `for try await` loop alive after `self` deallocates (retaining the Kotlin `viewModel` inside the closure) instead of breaking immediately.
3. **1-frame initial-state lag:** All 7 ViewModels initialize `@Observable` properties to empty defaults and wait for the async `Task` turn even though Kotlin `KotlinTypedStateFlow` exposes `public var value: Element` synchronously (verified in generated `KotlinCoroutineSupport.swift`).
4. **Duplicated observation boilerplate & live test dependencies:** All 7 ViewModels duplicate identical `stateTask`/`effectsTask` and `@ObservationIgnored private nonisolated(unsafe) var` plumbing, while `PlatformNavigationShellTests` instantiates live `MetroHelper.shared.getFavoritesViewModel()` (host SQLite DB) and `MetroHelper.shared.getFeedViewModel()` (live Unsplash HTTP in `init`).

## Options Evaluated
| Area | Option A | Option B | Verdict |
| :--- | :--- | :--- | :---: |
| **`fetchRandomPhotoId` Safety** | Guarantee `completion(nil)` via `didComplete` + `defer` inside `FeedViewModel` | Edit `PhotosFeedView.swift` timeout/state | **Option A** *(keeps View untouched & Wave 1 disjoint)* |
| **Observation Boilerplate** | Extract `@MainActor` `MviObservation.swift` helper with sync hydration + safe `weak owner` exit | Inline fixes across all 15 loops | **Option A** |

## Architecture / Workstreams
1. **Guarantee `FeedViewModel.fetchRandomPhotoId(completion:)` Completion (`FeedViewModel.swift`)**:
   * Track `var didComplete = false` with a `defer` fallback calling `completion(nil)` whenever the task throws, is cancelled, terminates without emitting `photo`/`error`, or `self` is released, ensuring `PhotosFeedView.isShaking` can never stay permanently `true`.
2. **Fix `weak self` Loop Termination & Synchronous Initial Hydration (`*ViewModel.swift`, `MviObservation.swift`)**:
   * Split `guard let self, let state = rawState as? ... else { continue }` into `guard let self else { break }` and `guard let typed = raw as? ... else { assertionFailure(...); continue }`.
   * Read `viewModel.state.value` synchronously during `init` across all 7 Swift ViewModels so seeded previews (`NavigationPreviewCache`) and initial search queries render on frame 0 without flicker.
   * Extract shared `@MainActor` state/effects observation helper (`iosApp/iosApp/Features/Common/MviObservation.swift`) encapsulating initial hydration, loop cancellation on deallocation, and task cleanup.
3. **Isolate `PlatformNavigationShellTests.swift` & Add Regression Tests**:
   * Replace live `MetroHelper.shared.getFavoritesViewModel()` and `MetroHelper.shared.getFeedViewModel()` calls in `PlatformNavigationShellTests` with isolated/stubbed `AppDependencies` test factories (no host SQLite or Unsplash network calls during unit tests).
   * Add unit tests verifying `FeedViewModel.fetchRandomPhotoId` invokes `completion` on cancellation/stream completion and verifying synchronous initial-state hydration from `state.value`.

## Target Files
* `iosApp/iosApp/Features/Common/MviObservation.swift` *(new)*
* [`iosApp/iosApp/Features/Feed/FeedViewModel.swift`](../iosApp/iosApp/Features/Feed/FeedViewModel.swift)
* [`iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift`](../iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift)
* [`iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift`](../iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift)
* [`iosApp/iosApp/Features/Search/SearchViewModel.swift`](../iosApp/iosApp/Features/Search/SearchViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift`](../iosApp/iosApp/Features/Collections/CollectionsFeedViewModel.swift)
* [`iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift`](../iosApp/iosApp/Features/Collections/CollectionDetailViewModel.swift)
* [`iosApp/iosApp/Features/Profile/UserProfileViewModel.swift`](../iosApp/iosApp/Features/Profile/UserProfileViewModel.swift)
* [`iosApp/iosAppTests/PlatformNavigationShellTests.swift`](../iosApp/iosAppTests/PlatformNavigationShellTests.swift)

## Wiki Impact
None *(deferred to Spec `121`)*.

## Skill Impact
None.

## Acceptance Criteria
- [ ] `FeedViewModel.fetchRandomPhotoId(completion:)` always invokes `completion` once, even on cancellation, error throw, or early stream termination.
- [ ] All state and effect observation loops exit immediately via `guard let self else { break }` (or weak owner check in `MviObservation`) when the ViewModel deallocates, with zero `continue`-on-nil retention.
- [ ] All 7 Swift ViewModels hydrate initial state synchronously from `viewModel.state.value` in `init`.
- [ ] Shared observation helper removes duplicated `stateTask`/`effectsTask` loop boilerplate cleanly with zero Swift 6 concurrency warnings.
- [ ] `PlatformNavigationShellTests` runs offline without touching host SQLite or live Unsplash endpoints, and new tests verify `fetchRandomPhotoId` and synchronous hydration.
- [ ] Both `iosApp` and `macosApp` unit tests, `swiftformat`, `swiftlint`, and Mode A visual snapshots pass.

## Verification Plan
* **Apple Unit Tests:** `xcodebuild` `test` for `iosApp` (`iosAppTests`) and `macosApp` (`macosAppTests`) with `CODE_SIGNING_ALLOWED=NO`.
* **Swift Formatting & Lint:** `swiftformat --lint iosApp/iosApp iosApp/iosAppTests` and `swiftlint lint iosApp/iosApp iosApp/iosAppTests`.
* **Visual Snapshot Regression:** `./scripts/ui-snapshot.sh macos-mode-a` and `./scripts/ui-snapshot.sh ios-mode-a`.
