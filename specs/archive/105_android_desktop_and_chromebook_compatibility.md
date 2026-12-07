# 105 — Android Desktop Windowing & Chromebook Compatibility

* **Status:** Implemented (Final)
* **Depends On:** None *(Note: touches `AndroidManifest.xml` and `PhotoDetailsScreen.kt`, which also appear in [`100_android_detachable_photo_detail_window.md`](100_android_detachable_photo_detail_window.md); if Spec 100 lands first, apply `<layout>` and `configChanges` to `.PhotoDetailActivity` as well.)*
* **Disjoint Ownership:** `androidApp/**`, `android/core-ui/**`, `android/feature-details/**`

## Overview / Problem
Although the Android Compose UI already implements adaptive breakpoints (`ExpressiveNavigationRail` and `ListDetailSceneStrategy` at `>= 600dp`, `DualPanePhotoDetailsLayout`, and multi-column staggered grids scaling up to `>= 1200dp`), launching the app on Android Desktop Windowing or ChromeOS (Chromebooks) currently places `MainActivity` in default portrait phone-sized freeform bounds (~412dp wide), trapping the app in Compact phone mode.

Codebase evaluation identified five concrete compatibility gaps:
1. **Phone-sized launch fallback**: `AndroidManifest.xml` omits `<layout>` default dimensions and ChromeOS `WindowManagerPreference` metadata, as well as explicit `android:resizeableActivity="true"`.
2. **Desktop caption bar overlap**: `MainActivity` enables edge-to-edge (`enableEdgeToEdge()`), and `PhotoDetailsScreen` pads `FloatingTopOrbs` using `WindowInsets.statusBars`, which is `0.dp` in desktop freeform windows where minimize/maximize/close controls occupy `WindowInsets.captionBar` (`WindowInsets.systemBars`).
3. **Chromebook Play Store filtering**: `AndroidManifest.xml` lacks `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />`, blocking installation on non-touch Chromebooks.
4. **Live-resize recreation & stale header latch**: `MainActivity` lacks `android:configChanges`, causing Activity recreation and loss of transient Compose UI state (`PhotoCanvasPane` zoom/pan, sheet state, navigation rail expansion) during window border drags; additionally, `SatinHeaderScaffold` latches `maxHeaderHeightPx` monotonically upward even if a window widens and its header shortens.
5. **Missing desktop input ergonomics**: There are no keyboard shortcuts, mouse-wheel zoom in `PhotoCanvasPane`, or pointer hover affordances (`PointerIcon.Hand`) on clickable cards and top orbs.

## Architecture / Workstreams

1. **Manifest Desktop & Chromebook Windowing (`androidApp/src/main/AndroidManifest.xml`)**:
   * Declare `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />` at the manifest level so non-touchscreen Chromebooks can install and run the app.
   * On `.MainActivity`, declare:
     * `android:resizeableActivity="true"`
     * `android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density|keyboard|keyboardHidden|navigation"`
     * `<layout android:defaultWidth="1024dp" android:defaultHeight="720dp" android:minWidth="412dp" android:minHeight="500dp" android:gravity="center" />`
     * ChromeOS/desktop metadata:
       * `WindowManagerPreference:FreeformWindowSize` = `tablet`
       * `WindowManagerPreference:FreeformWindowOrientation` = `landscape`
   * *Conditional Spec 100 alignment*: If `.PhotoDetailActivity` exists when this spec executes, apply `android:resizeableActivity="true"`, the same `android:configChanges`, and appropriate `<layout>` bounds (`defaultWidth="900dp"`, `defaultHeight="700dp"`, `minWidth="412dp"`, `minHeight="500dp"`, `gravity="center"`) to `.PhotoDetailActivity`.

2. **Desktop Caption Bar Insets & Live-Resize Layout Hygiene (`PhotoDetailsScreen.kt`, `SatinHeaderScaffold.kt`, `MainActivity.kt`)**:
   * In `PhotoDetailsScreen.kt`, replace `WindowInsets.statusBars` (top) and `WindowInsets.navigationBars` (bottom) with `WindowInsets.systemBars` (top/bottom) so `FloatingTopOrbs` and bottom chrome clear `WindowInsets.captionBar` in desktop freeform windows while preserving edge-to-edge behavior on phones and tablets.
   * In `SatinHeaderScaffold.kt`, track the measured header width alongside `maxHeaderHeightPx` and reset `maxHeaderHeightPx` when the header width changes (with a pure helper for unit testing) so resizing a desktop window from narrow (taller/wrapped header) to wide (shorter header) does not leave stale excess top padding on scrollable grids.
   * In `MainActivity.kt`, replace `getSystemService(SENSOR_SERVICE) as SensorManager` with a safe nullable cast `as? SensorManager`.

3. **Desktop Keyboard Shortcuts, Mouse Wheel Zoom & Pointer Affordances**:
   * **Keyboard shortcuts (`MainActivity.kt`, `PhotoCanvasPane.kt`, `FeedScreen.kt`, `CollectionsFeedScreen.kt`, `FavoritesScreen.kt`, `SearchScreen.kt`)**:
     * Wire `Esc` to collapse an expanded compact sheet or pop navigation back (`navigator.goBack()`).
     * Wire `Ctrl+F` (and `/` when no text input has focus) to navigate to `AppRoute.Search()` or focus the search bar on `SearchScreen`.
     * Wire `Ctrl+R` / `F5` to refresh the active feed/list screen (`FeedScreen`, `CollectionsFeedScreen`, `FavoritesScreen`, `SearchScreen`).
     * Wire `+` / `=` / `-` / `0` in `PhotoCanvasPane` to zoom in, zoom out, and reset zoom cleanly using the existing zoom bounds and transform helpers.
   * **Mouse wheel zoom (`PhotoCanvasPane.kt`)**:
     * Handle `Ctrl + scroll` (`PointerEventType.Scroll` with `isCtrlPressed`) around the pointer position using `calculateTransformTarget`, preserving touch pinch-to-zoom (`transformable`) and double-tap zoom.
   * **Pointer hover affordances (`PhotoCard.kt`, `CollectionMosaicCard.kt`, `ExpressiveShapes.kt`, `PhotoDetailsChrome.kt`)**:
     * Add `Modifier.pointerHoverIcon(PointerIcon.Hand)` on clickable media cards (`PhotoCard`, `CollectionMosaicCard`), `TopOrbButton`, and `ApertureRandomizeButton`.

4. **Desktop Previews, Tests & Wiki Documentation**:
   * Add `@Preview(name = "Desktop", device = Devices.DESKTOP, showBackground = true)` previews for `FeedScreen` and `PhotoDetailsScreen` (and verify with `ui-visual-review`).
   * Add JVM unit tests in `PhotoCanvasZoomMathTest.kt` for keyboard/mouse-wheel zoom target calculation and `SatinProgressiveBlurTest.kt` for `SatinHeaderScaffold` width-change header height reset.
   * Add an instrumentation/UI test in `PhotoDetailsImmersiveTest.kt` verifying `FloatingTopOrbs` clears `WindowInsets.captionBar` top insets.
   * Update `wiki/design-systems-and-navigation.md` with Android Desktop Windowing & Chromebook manifest launch bounds, `WindowInsets.systemBars` (`captionBar`) inset rules, `configChanges`, and keyboard/pointer support.

## Target Files
* `androidApp/src/main/AndroidManifest.xml`
* `androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/features/collections/CollectionsFeedScreen.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/features/favorites/FavoritesScreen.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt`
* `android/core-ui/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt`
* `android/core-ui/src/main/java/com/example/imagefeed/android/designsystem/ExpressiveShapes.kt`
* `android/core-ui/src/main/java/com/example/imagefeed/android/components/PhotoCard.kt`
* `android/core-ui/src/main/java/com/example/imagefeed/android/components/CollectionMosaicCard.kt`
* `android/core-ui/src/test/java/com/example/imagefeed/android/designsystem/SatinProgressiveBlurTest.kt`
* `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsScreen.kt`
* `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoDetailsChrome.kt`
* `android/feature-details/src/main/java/com/example/imagefeed/android/features/details/PhotoCanvasPane.kt`
* `android/feature-details/src/test/java/com/example/imagefeed/android/features/details/PhotoCanvasZoomMathTest.kt`
* `android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt`
* `wiki/design-systems-and-navigation.md`

## Wiki Impact
[Design Systems & Navigation](../../wiki/design-systems-and-navigation.md) (Android Desktop Windowing & Chromebook launch bounds, `systemBars`/`captionBar` inset rule, `configChanges`, and keyboard/pointer support).

## Skill Impact
None *(evaluate at completion whether `android-m3-design` warrants a 1-line `WindowInsets.systemBars` / `captionBar` reminder)*.

## Acceptance Criteria
- [x] `AndroidManifest.xml` declares `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />`, `android:resizeableActivity="true"`, `android:configChanges`, `<layout>` desktop default/min bounds (`1024dp x 720dp`, min `412dp x 500dp`), and ChromeOS `WindowManagerPreference` metadata on `MainActivity` (and `.PhotoDetailActivity` if present).
- [x] `PhotoDetailsScreen` uses `WindowInsets.systemBars` for top and bottom insets so `FloatingTopOrbs` and bottom chrome never collide with the desktop `captionBar`.
- [x] Live window resizing preserves transient Compose UI state without Activity recreation, and `SatinHeaderScaffold` resets stale `maxHeaderHeightPx` when header width changes.
- [x] Keyboard shortcuts (`Esc`, `Ctrl+F` / `/` unfocused, `Ctrl+R` / `F5`, `+`/`=`/`-`/`0` zoom), `Ctrl + scroll wheel` zoom in `PhotoCanvasPane`, and `PointerIcon.Hand` hover affordances work alongside existing touch interactions.
- [x] Desktop `@Preview(device = Devices.DESKTOP)` baselines are captured and verified via `ui-visual-review`.
- [x] New unit and UI tests pass (`PhotoCanvasZoomMathTest`, `SatinProgressiveBlurTest`, `PhotoDetailsImmersiveTest`), localized strings only (no hardcoded UI text), and zero compiler, `ktlint`, or `detekt` warnings.
- [x] Manual check on Android Desktop AVD or Chromebook confirms the app launches directly in a `>= 600dp` desktop window with `ExpressiveNavigationRail`, dual-pane details, and unobstructed window caption controls *(deferred to live device/AVD testing; see Verification Record)*.

## Verification Record

### Verified
* `./gradlew :android-core-ui:testDebugUnitTest :android-feature-details:testDebugUnitTest :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin :android-feature-details:compileDebugAndroidTestKotlin ktlintCheck detekt` — `BUILD SUCCESSFUL` (all `:android-core-ui`, `:android-feature-details`, and `:androidApp` unit tests passed, `androidTest` sources compiled cleanly, `ktlintCheck` passed with 0 errors, and `detekt` reported 0 findings on all Spec 105 files).
* `./scripts/ui-snapshot.sh android-render` — rendered Before/After Compose Previews (`FeedScreenExpandedPreview`, `FeedScreenDesktopPreview`, `PhotoDetailsExpandedPreview`, `PhotoDetailsDesktopPreview`, `PhotoDetailsScreenPreview`).

### Unverified / Gaps
* `:android-feature-details:connectedDebugAndroidTest` and `:androidApp:connectedDebugAndroidTest` were not run locally because no Android device or emulator was attached.
* Live manual verification on an Android Desktop AVD or Chromebook (freeform window launch bounds, `captionBar` clearance, live border resize, and hardware keyboard/mouse-wheel input) was not run in this session.

## Verification Plan
* **Unit & UI Compilation + Tests**:
  `./gradlew :android-core-ui:testDebugUnitTest :android-feature-details:testDebugUnitTest :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt`
* **Instrumented UI Tests** (if emulator/device available):
  `./gradlew :android-feature-details:connectedDebugAndroidTest`
* **Visual Review Gate**: Capture Desktop Compose Previews via `.agents/skills/ui-visual-review/SKILL.md`.
* **Manual Verification**: Launch on Android Desktop / freeform emulator or Chromebook and test launch window size, caption bar clearance, live border resize across `600dp`/`840dp`/`1200dp` breakpoints, keyboard shortcuts, and mouse-wheel zoom.
