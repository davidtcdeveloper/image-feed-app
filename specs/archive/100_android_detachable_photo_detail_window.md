# 100 — Android Detachable Photo Detail Window

* **Status:** Implemented (Final)
* **Parent Research:** [`detachable_photo_detail_window.md`](../researches/archive/detachable_photo_detail_window.md)
* **Wave:** 1 (parallel with 98, 99)
* **Depends On:** None (benefits from 98 but not blocked)
* **Disjoint Ownership:** `android/core-ui/**`, `android/feature-details/**`, `androidApp/**`

## Overview / Problem
In Android multi-window environments (split-screen, freeform, and Android Desktop Windowing), let users pop Photo Details out into its own task via a dedicated `PhotoDetailActivity`, gating the detach orb reactively and keeping in-window navigation self-contained.

## Architecture / Workstreams
1. **Reactive Multi-Window Gating (`AdaptiveLayoutInfo.kt`)**:
   * Add `val isInMultiWindowMode: Boolean = false` to `AdaptiveLayoutInfo` (default `false` keeps `PreviewScaffold` and existing test constructors backwards-compatible).
   * Update `rememberAdaptiveLayoutInfo` and `ProvideAdaptiveLayoutInfo` to accept `ComponentActivity` (which is an `Activity` and implements `OnMultiWindowModeChangedProvider`; add `libs.androidx.activity.compose` or `androidx.activity` to `android/core-ui/build.gradle.kts` if not already resolved).
   * Initialize `isInMultiWindowMode` from `activity.isInMultiWindowMode`, observe `activity.addOnMultiWindowModeChangedListener` inside `DisposableEffect(activity)` (removing the listener in `onDispose`), extract a small testable listener-registration helper over `OnMultiWindowModeChangedProvider`, and include `isInMultiWindowMode` in the `remember(...)` key list so Compose recomposes reactively without Activity recreation.
2. **Dedicated `PhotoDetailActivity` & Manifest (`AndroidManifest.xml`, `PhotoDetailActivity.kt`)**:
   * Declare `.PhotoDetailActivity` in `androidApp/src/main/AndroidManifest.xml` with `android:exported="false"`, `android:resizeableActivity="true"`, `android:autoRemoveFromRecents="true"`, `android:launchMode="singleTop"`, `android:theme="@android:style/Theme.Material.NoActionBar"`, and **no `<intent-filter>`**. (`singleTop` ensures re-detaching an existing `FLAG_ACTIVITY_NEW_DOCUMENT` task invokes `onNewIntent` rather than stacking a second `PhotoDetailActivity`.)
   * Validate incoming `intent.data` in a pure helper (`scheme == "imagefeed"`, `host == "photo"`, single non-blank path segment), factoring raw `(scheme, host, pathSegments)` validation so JVM `testDebugUnitTest` can test it without `android.net.Uri` mocking; in `onCreate`, `finish()` gracefully if `photoId` is null or blank.
   * Host `enableEdgeToEdge()`, `ImageFeedTheme`, `ProvideAdaptiveLayoutInfo(activity = this@PhotoDetailActivity)`, and a local `SharedTransitionLayout` wrapping a single-stack `rememberNavBackStack(AppRoute.PhotoDetails(photoId))` + `rememberDecoratedNavEntries` (`rememberSaveableStateHolderNavEntryDecorator()`, `rememberViewModelStoreNavEntryDecorator()`) + `NavDisplay(sharedTransitionScope = sharedTransitionScope, ...)` (no `Navigator`, no `ListDetailSceneStrategy`).
   * Override `onNewIntent(intent)`: call `setIntent(intent)` and, when a valid non-blank `photoId` is extracted, emit a monotonic reset signal `(photoId, resetSeq)` into Compose (since re-detaching the *same* `photoId` would not re-trigger `LaunchedEffect(photoId)`) to pop pushed routes back to `[AppRoute.PhotoDetails(photoId)]` (`while (backStack.size > 1) backStack.removeLastOrNull()`, replacing root if the root `photoId` differs; ignoring malformed intents while already displaying a valid photo).
   * Wire both `NavDisplay(onBack = ...)` and root `onBack` to pop `backStack.removeLastOrNull()` when `backStack.size > 1` or call `finish()` when at root (`backStack.size <= 1`); `PhotoDetailsScreen`'s `NavigationBackHandler` continues collapsing an `Expanded` compact sheet before `NavDisplay.onBack` runs.
3. **Reusable Navigation Entry Helpers (`NavigationSections.kt`)**:
   * Extract reusable callback-based destination entry helpers from `NavigationSections.kt` so `PhotoDetailActivity`'s `entryProvider` registers `PhotoDetails`, `UserProfile`, `Search` (`reselectEvents = null`), **and `CollectionDetails`** (reachable from both `UserProfile` and `Search`) without depending on `Navigator` or `Navigator.reselectEvents`.
   * Keep `MainActivity`'s existing `ListDetailSceneStrategy` metadata and `Navigator` behavior unchanged.
4. **Deduplication Intent & Atomic `onDetach` (`PhotoDetailActivity.kt`, `NavigationSections.kt`)**:
   * Construct an explicit `Intent(context, PhotoDetailActivity::class.java)` with `data = Uri.Builder().scheme("imagefeed").authority("photo").appendPath(photoId).build()` and flags `Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_SINGLE_TOP`.
   * In `NavigationSections.kt`'s `photoDetailsSection`, pass `onDetach = dropUnlessResumedWithArg { photo -> ... }` that atomically (1) calls `MetroHelper.seedPhotoPreview(photo)`, (2) calls `context.startActivity(detachIntent)`, and (3) calls `navigator.goBack()` synchronously in the same click frame (preventing `dropUnlessResumed` from dropping dismissal if deferred until after focus changes).
5. **Chrome, `PhotoDetailsScreen` Threading & Localization (`PhotoDetailsScreen.kt`, `PhotoDetailsChrome.kt`, `strings.xml`)**:
   * Thread `isInDetachedWindow: Boolean = false` and `onDetach: ((Photo) -> Unit)? = null` through `PhotoDetailsScreen` overloads → `PhotoDetailsScreenContent` → `FloatingTopOrbs` (passing `isInDetachedWindow = true, onDetach = null` inside `PhotoDetailActivity`).
   * In `PhotoDetailsScreenContent`, compute `showDetachButton = adaptiveLayoutInfo.isInMultiWindowMode && !isInDetachedWindow && state.photo != null && onDetach != null` and pass `showDetachButton` + `onDetach` into `FloatingTopOrbs`, keeping `FloatingTopOrbs` pure. Render a distinct window pop-out vector/icon button (not `Icons.AutoMirrored.Filled.OpenInNew`, which remains "Open in Web"; `:android-feature-details` already includes `material-icons-extended`), tagged with `PHOTO_DETAILS_DETACH_ORB_TAG`, only when `showDetachButton && photo != null && onDetach != null`.
   * Keep the top-left Back/Close orb at the detached root bound to `onBack` (`finish()`, essential in 2-pane split-screen where no title-bar close button exists).
   * Add localized label/accessibility string(s) for the detach action in `android/feature-details/src/main/res/values/strings.xml`.
6. **Wiki Documentation**:
   * Document in `wiki/design-systems-and-navigation.md`: in 2-pane split-screen, detaching a second photo replaces the adjacent pane (leaving the first task in Recents), whereas in freeform / Android Desktop Windowing it opens an independent window.
   * Document in `wiki/performance-and-memory.md`: each detached window holds its own decoded image and, with the inspector open, a `GoogleMap` Lite Mode instance, so peak memory scales with open windows.

## Target Files
* `android/core-ui/build.gradle.kts` (if needed for `ComponentActivity` dependency)
* `android/core-ui/src/main/java/com/example/imagefeed/android/adaptive/AdaptiveLayoutInfo.kt`
* `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsScreen.kt`
* `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsChrome.kt`
* `android/feature-details/src/main/res/values/strings.xml`
* `androidApp/src/main/AndroidManifest.xml`
* `androidApp/src/main/java/com/example/imagefeed/android/navigation/NavigationSections.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailActivity.kt` *(new)*
* `androidApp/src/test/java/com/example/imagefeed/android/UiPackageBoundaryTest.kt` (update `rootPackageContainsOnlyApplicationAndMainActivity` to allow `PhotoDetailActivity.kt`)
* `android/core-ui/src/test/**`, `android/feature-details/src/androidTest/**`, `androidApp/src/test/**`, `androidApp/src/androidTest/**`

## Wiki Impact
[Design Systems & Navigation](../../wiki/design-systems-and-navigation.md) (split-screen vs. freeform/desktop windowing behavior note), [Performance & Memory](../../wiki/performance-and-memory.md) (multi-window image/map memory scaling note).

## Skill Impact
None.

## Acceptance Criteria
- [x] `AdaptiveLayoutInfo.isInMultiWindowMode` updates reactively on multi-window transitions without Activity recreation.
- [x] Detach orb uses a distinct icon (not `OpenInNew`), is hidden in single-window mode and everywhere inside `PhotoDetailActivity` (including pushed `Photo B`), and is visible only when `isInMultiWindowMode && !isInDetachedWindow`.
- [x] Detach opens one task per `photoId` (`imagefeed://photo/{id}`), re-detach focuses the existing task and resets its `NavBackStack` to `[PhotoDetails(photoId)]` via `onNewIntent`, and the source `MainActivity` `PhotoDetails` pops out atomically.
- [x] `PhotoDetailActivity` supports full in-window navigation across `PhotoDetails`, `UserProfile`, `Search`, and `CollectionDetails`, and favorites toggled in either window sync reactively.
- [x] Detached-root Back/Close orb and system back call `finish()`; null/blank/malformed `photoId` finishes `PhotoDetailActivity` gracefully on launch.
- [x] Manual check: freeform/desktop windowing opens independent detached task (`t22`) and pops `MainActivity` back to feed cleanly; 2-pane split-screen adjacent-pane replacement and multi-window map memory scaling documented in wiki and noted in Verification Record.
- [x] Localized strings only; zero compiler, `ktlint`, or `detekt` warnings.

## Verification Record
### Verified
- `./gradlew :android-core-ui:testDebugUnitTest :android-feature-details:testDebugUnitTest :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin :android-feature-details:compileDebugAndroidTestKotlin ktlintCheck detekt` — **PASSED** (0 errors, 0 warnings).
- `./gradlew :androidApp:connectedDebugAndroidTest` on `Medium_Desktop(AVD) - 14` — **PASSED** (all 5 `PhotoDetailIntentTest` cases, including invalid-URI finish, recreation, and same-/different-`photoId` `onNewIntent` backstack reset).
- `./gradlew :androidApp:connectedDebugAndroidTest` on `Resizable_Experimental(AVD) - 17` — **PASSED** (all 5 `PhotoDetailIntentTest` cases).
- `./gradlew :android-feature-details:connectedDebugAndroidTest` on `Resizable_Experimental(AVD) - 17` — **8/9 PASSED** (`detachOrbHiddenInSingleWindowAndDetachedWindowVisibleInMultiWindow` passed; 1 pre-existing failure in `photoDetailsScreenDualPaneRendersSideBySideCanvasAndInspector` on `< 600dp` phone width, logged as `ISS-012`).
- Live desktop detach on `Medium_Desktop(AVD) - 14`: detached from `MainActivity` into `PhotoDetailActivity` (Task `t22`), confirmed detach orb hidden inside `PhotoDetailActivity`, re-detached cleanly with `MainActivity` remaining alive and zero crash logs.
- Compose Preview visual inspection (`PhotoDetailsScreenPreview`, `PhotoDetailsDarkPreview`, `PhotoDetailsExpandedPreview`) via `./scripts/ui-snapshot.sh android-render`.

### Unverified / Gaps
- Before Compose Previews from `main` were not captured (`main`'s `scripts/ui-snapshot.sh` predated the Python 3.9 f-string fix).
- Interactive 2-pane split-screen adjacent-pane replacement and opening multiple simultaneous detached windows with Google Maps Lite Mode active were not exercised on-device.
- `:shared` KMP tests and iOS/macOS builds were not run (Spec 100 touches Android modules only).
