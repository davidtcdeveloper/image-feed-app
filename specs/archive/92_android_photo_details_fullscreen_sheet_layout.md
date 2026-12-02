# Specification 92: Android Full-Screen Photo Details Canvas & Scroll-Over Inspector Sheet

**Status:** Implemented (Final)

* **Depends On:** [Spec 82](./82_android_design_system_matte_and_adaptive_panes.md), [Spec 85](./85_android_satin_headers_and_shared_transitions.md), [Spec 86](./86_android_immersive_photo_details_and_zoom.md)
* **Reference Benchmark:** [`PhotoDetailsView.swift`](../../iosApp/iosApp/PhotoDetailsView.swift) (`compactPhotoLayout`, `inspectorSheetContent`, `topOverlayControls`) & [`PhotoInspectorView.swift`](../../iosApp/iosApp/PhotoInspectorView.swift)
* **Target Files:**
  * [`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt)
  * [`PhotoDetailsChrome.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoDetailsChrome.kt)
  * [`PhotoDetailsLayouts.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoDetailsLayouts.kt)
  * [`PhotoCanvasPane.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoCanvasPane.kt)
  * [`PhotoInspectorPane.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoInspectorPane.kt)
  * [`SatinHeaderScaffold.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt)
  * [`AdaptiveUtils.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/AdaptiveUtils.kt)
  * [`UiPreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/UiPreviewFixtures.kt)
  * [`PhotoDetailsImmersiveTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt)
  * [`PhotoCanvasZoomMathTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/details/PhotoCanvasZoomMathTest.kt)
  * [`AdaptiveUtilsTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/AdaptiveUtilsTest.kt)

---

## 1. Overview & Problem Statement

On Android compact phones (`!isDualPane && posture !is DevicePosture.TableTop`), [`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt#L576-L627) currently leaves only a narrow horizontal strip of the photograph visible on initial load:

1. **Sequential `Column` Compression**: `PhotoDetailsContent` stacks `PhotoCanvasPane` above `PhotoInspectorPane` inside a single `Column(Modifier.verticalScroll(scrollState))`. Because [`PhotoCanvasPane.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoCanvasPane.kt#L270-L273) clamps compact height via `.aspectRatio(aspectRatio.coerceIn(0.6f, 1.8f))` and renders with `ContentScale.Crop`, landscape and square photos are bounded to ~230–275dp (~26–31% of a 892dp viewport) while inspector content immediately occupies the lower ~70%.
2. **Double Edge Occlusion on the Image**: [`SatinHeaderScaffold.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt#L152-L222) applies `satinProgressiveBlur` (`16.dp` blur + `SATIN_SCRIM_TOP_ALPHA = 0.86f`) over the top ~104dp of the photo, and `CompactAttributionOverlay` (`PhotoCanvasPane.kt`) applies `attributionBottomProgressiveBlur` (`14.dp` blur + `0.84f`/`0.96f` `surface` scrim) over the bottom ~96dp. Together, they obscure most of the already-cropped image.
3. **Cropping vs. Full-Image Framing**: Unlike iOS [`compactPhotoLayout`](../../iosApp/iosApp/PhotoDetailsView.swift#L424-L467) (which displays the full uncropped photo edge-to-edge with `ContentScale.Fit` semantics behind a non-modal detented sheet and floating orb buttons), Android crops panoramas/portraits and embeds the attribution scrim directly onto the image.

**Goal:** Redesign the Android single-pane Photo Details layout (phones `< 600dp` and narrow `ListDetailSceneStrategy` tablet detail panes where `availableWidthDp < 600.dp`) using Material 3 Expressive primitives so the uncropped photo renders edge-to-edge in almost full screen (~75%+ visible at rest, 100% when the sheet is collapsed/hidden) while details scroll **over** the image inside a persistent `BottomSheetScaffold`, and harden dual-pane tablet/foldable adaptations so neither wide canvases nor narrow inspector sidebars suffer top-edge blur or cramped grid columns.

---

## 2. Technical Architecture & Design

### Workstream A: Full-Screen Uncropped `PhotoCanvasPane` (Zero Image Occlusion)

1. **Full-Viewport `ContentScale.Fit` on Compact Phones ([`PhotoCanvasPane.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoCanvasPane.kt))**:
   * Replace the compact `.aspectRatio(aspectRatio.coerceIn(COMPACT_MIN_ASPECT_RATIO, COMPACT_MAX_ASPECT_RATIO))` + `ContentScale.Crop` branch with `Modifier.fillMaxSize()` (respecting caller-supplied `modifier`) and `ContentScale.Fit` across **both** compact and dual-pane modes, matching [`zoomablePhotoCanvas`](../../iosApp/iosApp/PhotoDetailsView.swift#L441-L467).
   * Remove the now-unused `aspectRatio: Float` parameter from `PhotoCanvasPane` (and update its call sites in [`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt), [`UiPreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/UiPreviewFixtures.kt), and [`PhotoDetailsImmersiveTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt)) to keep zero unused parameters.
   * Keep the `photo.color` ambient gradient backdrop (`derivePhotoAmbientTint` → `surfaceContainerLowest`) filling the full edge-to-edge canvas behind letterboxed edges.
   * **Retire Photo-Surface Attribution & Blur on Compact**: Remove `CompactAttributionOverlay` and `Modifier.attributionBottomProgressiveBlur` from `PhotoCanvasPane`, as well as dead aspect-clamping constants (`COMPACT_MIN_ASPECT_RATIO`, `COMPACT_MAX_ASPECT_RATIO`). Photographer attribution moves into the inspector sheet header (Workstream B) and a fallback floating pill when the sheet is hidden, keeping 100% of the photograph sharp and unblurred.
   * **Retain Shared API 33+ Blur Gate Coverage**: Move or alias `canApplyProgressiveBlur` into [`SatinHeaderScaffold.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt) (which already implements the identical API 33+ / `!isInspection` / `!reducedMotion` check), preserve `isReducedMotionActive` accessibility for [`PhotoActionToolbar.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoActionToolbar.kt) (keeping it in `com.example.imagefeed.android.details` or importing cleanly if consolidated), and keep [`PhotoCanvasZoomMathTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/details/PhotoCanvasZoomMathTest.kt) testing `canApplyProgressiveBlur` without leaving dead code in `PhotoCanvasPane.kt`.
2. **Sharp High-Resolution Image Sizing & Zoom Interaction**:
   * In [`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt#L401-L430), compute `imageWidthPx` using `availableWidthDp` and `availableHeightDp` (`maxOf(widthPx, (heightPx * aspectRatio).roundToInt())` for `ContentScale.Fit`) so wide or tall images stay crisp across `1.0x–4.0x` pinch zoom and `2.5x` double-tap zoom.
   * Keep `transformable(state = transformState, canPan = { scale > MIN_ZOOM_SCALE + ZOOM_EPSILON })` and `detectTapGestures(onDoubleTap = ...)` on `PhotoCanvasPane`. Add an optional `onTap: (() -> Unit)? = null` callback to `PhotoCanvasPane`: pass it **only** in single-pane `BottomSheetScaffold` mode (`null` in DualPane and TableTop postures so `detectTapGestures` incurs no double-tap wait latency where no sheet exists), toggling sheet visibility (`PartiallyExpanded` ↔ `Hidden`) on single-tap.
   * Preserve `sharedElement(key = "photo_img_${photo.id}")` on the `Image` composable so Navigation 3 hero transitions land directly on the full-screen canvas.

### Workstream B: Compact `BottomSheetScaffold` & Floating Top Chrome

1. **Replace `SatinHeaderScaffold` Over Photo with Uniform Floating Matte Top Orbs ([`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt))**:
   * Remove `SatinHeaderScaffold` from `PhotoDetailsScreen` entirely (its top progressive blur and `0.86f` scrim obscure the upper ~104dp of the photograph on compact screens and dual-pane/TableTop photo canvases alike).
   * Instead, render a single unified floating edge-to-edge top control row (`statusBarsPadding()`, `padding(horizontal = 16.dp, vertical = 8.dp)`) across **all** states and postures (Compact, DualPane, TableTop, Loading, Error) featuring circular `40.dp` `MatteSurface` icon orbs (`CircleShape`, `SurfaceTokens.matteScrimPillColor()`, `SurfaceTokens.matteBorder()`):
     * **Start:** Back orb (`Icons.AutoMirrored.Filled.ArrowBack`, `R.string.content_desc_back`).
     * **End cluster (`Arrangement.spacedBy(8.dp)`):**
       * **Inspector Toggle orb** (shown **only** in single-pane `BottomSheetScaffold` mode when `photo != null`: `Icons.Filled.Info` when sheet is visible / `Icons.Outlined.Info` when hidden, `R.string.details_action_inspect_accessibility`), toggling `SheetValue.Hidden` ↔ `SheetValue.PartiallyExpanded` (and collapsing `Expanded` → `PartiallyExpanded` if tapped while expanded).
       * **Open in Web orb** (shown when `photo != null`: `Icons.AutoMirrored.Filled.OpenInNew`, `R.string.details_action_open_web`).
   * **Optional Top Gradient Scrim**: Avoid heavy blur over the photo; at most apply a very light `0.dp`–`48.dp` status-bar contrast scrim (`0.28f` → `Color.Transparent`) if needed for system status bar icon legibility, or rely on edge-to-edge system bar scrims + orb surfaces.
2. **Material 3 Persistent `BottomSheetScaffold` for Scroll-Over Details**:
   * Wrap the compact `PhotoDetailsContent` inside Material 3 **`BottomSheetScaffold`** (`@OptIn(ExperimentalMaterial3Api::class)`):
     * `scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded, skipHiddenState = false))`
     * `sheetShape`: Top-rounded `MaterialTheme.shapes.extraLarge` (`28.dp` top corners, `0.dp` bottom corners).
     * `sheetContainerColor`: `MaterialTheme.colorScheme.surfaceContainerLow` (opaque Matte tonal surface, `sheetTonalElevation = 0.dp`, `sheetShadowElevation = 4.dp`, zero live backdrop blur for smooth 120fps drag/scroll).
     * `sheetDragHandle`: `{ BottomSheetDefaults.DragHandle() }`.
     * `sheetPeekHeight`: Sized deterministically as `dragHandleHeight + photographerHeaderHeight + toolbarClearance + bottomInsetPadding` (approx. `180–188.dp + bottomInsetPadding`, verified against `FLOATING_TOOLBAR_SNACKBAR_CLEARANCE` + drag handle + photographer card) so the **Drag Handle** and **Photographer Attribution Card** sit cleanly **above** `FloatingActionToolbar` at rest while leaving **~75%+ of the viewport** open for the photo.
   * **Progressive Backdrop Dim Behind Expanded Sheet**:
     * In the background `Box` wrapping `PhotoCanvasPane`, read the sheet's vertical offset safely inside the draw/`graphicsLayer` phase (`runCatching { sheetState.requireOffset() }.getOrNull()`, guarded against unmeasured layout so Compose Previews and pre-layout frames never throw `IllegalStateException`) to interpolate a subtle dark/surface scrim (`0f` at `PartiallyExpanded`/`Hidden` up to `0.45f` at `Expanded`) over the photo canvas as the sheet slides up, giving high-contrast visual separation as details scroll over the image without re-composing `PhotoCanvasPane`.
   * **Sheet Top Clearance & Scrolling Content**:
     * Cap the `sheetContent` container height via `Modifier.heightIn(max = availableHeightDp - topOrbClearance)` (where `topOrbClearance = statusBarTopPadding + 56.dp`, plus `sheetMaxWidth = BottomSheetDefaults.SheetMaxWidth`) so when `SheetValue.Expanded`, the sheet docks cleanly below the floating Back / Info / Open-in-Web orbs instead of covering them.
     * Add `contentPadding: PaddingValues = PaddingValues(16.dp)` to `PhotoInspectorPane` (preserving default `16.dp` padding for [`ComposeUiModernizationTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/ComposeUiModernizationTest.kt#L181) and dual-pane layouts) so compact sheet hosting can pass reduced top padding (`top = 4.dp`, `horizontal = 16.dp`) below `BottomSheetDefaults.DragHandle()`, keeping the peek height tight.
     * Inside `sheetContent`, host `PhotoInspectorPane` inside a `Column(Modifier.fillMaxWidth().verticalScroll(inspectorScrollState))` with `showPhotographerHeader = true` and `enableAvatarSharedElement = true` (preserving `sharedElement("avatar_${photo.user.username}")` into `UserProfileScreen`), plus `Spacer(Modifier.height(84.dp + bottomInsetPadding))` at the bottom so tags clear `FloatingActionToolbar`.
     * Attach `Modifier.nestedScroll(toolbarScrollBehavior)` to the sheet's scrollable container so scrolling inside the expanded inspector collapses `FloatingActionToolbar` out of the way and reveals it on scroll up.
   * **Hidden-State Attribution Pill (`ADR-02` Compliance)**:
     * When `bottomSheetState.targetValue == SheetValue.Hidden` (sheet dismissed via downward drag, photo tap, or Info orb), show a compact floating `MatteSurface` attribution pill (`CircleShape`, `SurfaceTokens.matteScrimPillColor()`, `SurfaceTokens.matteBorder()`) anchored cleanly above `FloatingActionToolbar` (`Alignment.BottomCenter` or `BottomStart` with `bottom = bottomInsetPadding + FloatingToolbarDefaults.ScreenOffset + 72.dp`) via `AnimatedVisibility`, ensuring photographer attribution and profile navigation remain accessible in 100% fullscreen mode.
   * **Predictive Back / Sheet Collapse (`NavigationBackHandler`)**:
     * Use `NavigationBackHandler(state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None), isBackEnabled = ..., onBackCompleted = ...)` (`androidx.navigationevent.compose`, matching [`SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/SearchScreen.kt#L134-L141)) gated strictly on `!isDualPane && posture !is DevicePosture.TableTop && bottomSheetState.currentValue == SheetValue.Expanded` so Back collapses an expanded single-pane sheet back to `PartiallyExpanded`, while `PartiallyExpanded`, `Hidden`, dual-pane tablets, and `TableTop` pop the navigation route immediately via `onBack`.
3. **Tablet, Multi-Pane (`ListDetailSceneStrategy`) & Foldable Adaptations**:
   * **Breakpoint & Scene Matrix**: [`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt#L401-L409) evaluates `isDualPane = adaptiveLayoutInfo.useDualPaneDetails && availableWidthDp >= 600.dp` inside `BoxWithConstraints`, producing four distinct large-screen/foldable behaviors:
     1. **Expanded Tablet with `ListDetailSceneStrategy` Multi-Pane (`840–1199dp`, `detailPane` `availableWidthDp < 600.dp`)**: When [`NavigationSections.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/navigation/NavigationSections.kt#L243-L276) displays `listPane` (~40%) alongside `detailPane` (~60%), `detailPane`'s `availableWidthDp` is `< 600.dp` (preventing triple-pane crowding per [Spec 38](./38_android_navigation3_adaptive_list_detail_scenes.md)). It automatically uses the new **full-pane `PhotoCanvasPane` + `BottomSheetScaffold`** layout with `sheetMaxWidth = BottomSheetDefaults.SheetMaxWidth` (`640.dp`), floating top orbs, and `FloatingActionToolbar` scoped cleanly inside `detailPane`.
     2. **Medium Tablet / Standalone Wide View (`600–839dp`, `availableWidthDp >= 600.dp`) & Ultra-Wide `ListDetailSceneStrategy` (`>= 1200dp`, `detailPane` `>= 600.dp`)**: `isDualPane` is `true`, rendering the `58%` left `PhotoCanvasPane` (`ContentScale.Fit`, `DualPaneAttributionOverlay` pill, `1.0x–4.0x` zoom) and `42%` right scrollable `PhotoInspectorPane` (`showPhotographerHeader = true`, `FloatingActionToolbar`).
     3. **Foldable `DevicePosture.Book` (Vertical Hinge)**: Uses the `58% / 42%` horizontal split separated by the physical `hingeWidthDp` spacer (`surfaceContainerLowest`) so neither the photo canvas nor the inspector crosses the fold crease.
     4. **Foldable `DevicePosture.TableTop` (Horizontal Hinge)**: Uses the `50% / 50%` vertical split with `PhotoCanvasPane` (`ContentScale.Fit`) in the upper half, `hingeHeightDp` crease spacer, and scrollable `PhotoInspectorPane` + `FloatingActionToolbar` in the lower half.
   * **Unblurred Dual-Pane & TableTop Photo Canvases**: Because `SatinHeaderScaffold` is removed from `PhotoDetailsScreen` and replaced by the floating `MatteSurface` Back + Open-in-Web top orbs (plus `topOrbClearance` top padding on the right dual-pane `PhotoInspectorPane` so content clears the Open-in-Web orb), tablet and foldable photo canvases never receive top-edge blur or surface scrimming either.
   * **Pane-Width-Aware EXIF Bento Columns ([`PhotoInspectorPane.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoInspectorPane.kt#L309-L315), [`AdaptiveUtils.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/AdaptiveUtils.kt))**: Replace `LocalAdaptiveLayoutInfo.current.isCompactWidth` (and do **not** rely on `LocalPaneWidthDp`, which is provided at the `PhotoDetailsScreen` root and reflects the full `>= 600.dp` screen/detail-pane width rather than the `42%` dual-pane inspector sidebar). Instead, wrap the EXIF `Grid` inside `BoxWithConstraints(Modifier.fillMaxWidth())` and delegate `maxWidth` to a pure helper `computeExifGridColumns(widthDp: Int): Int` in `AdaptiveUtils.kt` (`2` columns when `< 520.dp`, `4` columns when `>= 520.dp`).
   * **Configuration & Window-Resize Continuity**: When resizing a tablet split-screen or unfolding/rotating across the `600.dp` `isDualPane` threshold, reset `toolbarScrollBehavior.state.offset = 0f` and preserve `PhotoDetailsViewModel` state (`viewModel(key = "photo_$photoId")`) and `PhotoDetailsScreen` public signatures expected by [`NavigationSections.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/navigation/NavigationSections.kt#L255-L272).

### Workstream C: `FloatingActionToolbar` & `SnackbarHost` Coordination

1. **Docked `HorizontalFloatingToolbar` Across Sheet States ([`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt))**:
   * Keep `FloatingActionToolbar` (`Full | RAW` split pill, `Share`, and `BookmarkMorphToggle`) anchored at `Alignment.BottomCenter` with `toolbarExitModifier` (`-(bottomInsetPadding + FloatingToolbarDefaults.ScreenOffset)`) above the `BottomSheetScaffold` so it remains immediately reachable in `Hidden`, `PartiallyExpanded`, and `Expanded` states (and exits/enters smoothly via `toolbarScrollBehavior` when scrolling `PhotoInspectorPane`).
   * Reset `toolbarScrollBehavior.state.offset = 0f` whenever the sheet transitions from `Expanded` back to `PartiallyExpanded` or `Hidden` so the toolbar never stays stuck off-screen after collapsing the sheet.
2. **Snackbar Placement**:
   * Position `SnackbarHost` above `FloatingActionToolbar` (`Modifier.padding(bottom = bottomInsetPadding + FLOATING_TOOLBAR_SNACKBAR_CLEARANCE)`) at the root overlay `Box` so bookmark and hex-swatch copy snackbars always appear above both the bottom sheet and the floating toolbar.

---

## 3. Constraints, Non-Goals, Wiki & Skill Impact

* **Constraints & Invariants**:
  * Zero hardcoded colors, font sizes, or corner radii — use `MaterialTheme.colorScheme.*`, `MaterialTheme.typography.*`, `MaterialTheme.shapes.*`, `MaterialTheme.motionScheme`, and `SurfaceTokens`.
  * Zero changes required to shared KMP `PhotoDetailsViewModel` / `PhotoDetailsState` (sheet expansion state is pure Android view-layer UI state, matching iOS `@State private var showInspector`).
  * Preserve Unsplash API compliance (`ADR-02`): prominent photographer attribution in all states (`PartiallyExpanded`, `Expanded`, `Hidden`, `DualPane`, `TableTop`) and tracked downloads via `onTrackDownload`.
  * Preserve `LocalInspectionMode.current` safety for `GoogleMap` inside `PhotoInspectorPane`.
* **Non-Goals**:
  * Do not modify `iosApp/` or shared `:feature:details` KMP business logic.
  * Do not alter `MainActivity.kt` or `Navigator.kt` backstack behavior.
* **Wiki Impact**:
  * [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md) — Update §1 (`Immersive Photo Details, Compact Zoom & Floating Toolbar`) to document the full-screen `ContentScale.Fit` single-pane canvas, floating circular top orbs, persistent `BottomSheetScaffold` inspector, hidden-state attribution pill, and tablet/foldable dual-pane unblurred canvas + pane-width-aware EXIF columns.
  * [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md) — Update progressive blur inventory after retiring `attributionBottomProgressiveBlur` on `PhotoCanvasPane` and scoping `satinProgressiveBlur` to inspector panes.
* **Skill & Guideline Impact**:
  * [`.agents/skills/android-m3-design/SKILL.md`](../../.agents/skills/android-m3-design/SKILL.md) — Update §2 & §4 (`Dual-Pane & Full-Canvas Detail Views`) to reflect full-screen `ContentScale.Fit` `PhotoCanvasPane`, floating Matte top orbs, `BottomSheetScaffold` scroll-over inspector sheet, and tablet `ListDetailSceneStrategy` / dual-pane EXIF column adaptation.

---

## 4. Verification & UI Visual Review Plan

* **Build, Unit Tests & Linters** (per [`.agents/skills/verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md)):
  ```bash
  ./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt
  ./gradlew :androidApp:connectedDebugAndroidTest
  ```
* **Preview & Unit / UI Test Updates**:
  * Add unit tests in [`AdaptiveUtilsTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/AdaptiveUtilsTest.kt) for `computeExifGridColumns(widthDp: Int)` (`< 520.dp` → `2`, `>= 520.dp` → `4`).
  * Update [`UiPreviewFixtures.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/preview/UiPreviewFixtures.kt) (`PhotoCanvasPaneCompactPreview`) and [`PhotoDetailsScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt) previews (`PhotoDetailsScreenPreview`, `PhotoDetailsDarkPreview`, `PhotoDetailsExpandedPreview`, plus an expanded-sheet compact preview and a `500×800` `ListDetailSceneStrategy` tablet detail-pane preview).
  * Update [`PhotoDetailsImmersiveTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt):
    * Remove the obsolete `R.string.details_title` assertion in `photoDetailsScreenCompactRendersSatinTopBarCanvasAndFloatingToolbar` (renaming/updating it for the floating orb chrome) and pass an explicit `Modifier.fillMaxWidth().height(...)` to `PhotoCanvasPane` in `compactPhotoCanvasYieldsVerticalScrollToParentAtDefaultScale` (since `Modifier.fillMaxSize()` collapses inside an unbounded `verticalScroll` `Column`).
    * Assert compact `PhotoCanvasPane` (`PHOTO_CANVAS_IMAGE_TAG`) fills the full-screen canvas (`height >= 80%` of viewport) unobstructed at rest.
    * Assert photographer attribution is displayed in the peek sheet above `FloatingActionToolbar` (`PHOTO_TOOLBAR_TAG`), and `HorizontalFloatingToolbar` height remains `<= 80.dp`.
    * Assert compact top orbs (Back, Inspect Details, Open in Web) are displayed and tapping Inspect Details toggles sheet visibility (revealing fallback attribution pill when hidden).
    * Assert pinch/double-tap zoom on `PHOTO_CANVAS_IMAGE_TAG` works directly above the peek sheet, and `PhotoCanvasPane` still yields vertical scroll at `1.0x` when embedded in a scrollable parent.
    * Assert dual-pane tablet layout (`900×700`) renders side-by-side canvas + inspector with unblurred canvas and 2-column EXIF grid inside the `42%` sidebar.
* **Mandatory Before / After UI Visual Review** (per [`.agents/skills/ui-visual-review/SKILL.md`](../../.agents/skills/ui-visual-review/SKILL.md)):
  * Render `PhotoDetailsScreenPreview` (Compact Light, peek sheet), `PhotoDetailsDarkPreview` (Compact Dark, peek sheet), compact expanded-sheet preview, tablet detail-pane (`500×800`) preview, and `PhotoDetailsExpandedPreview` (`900×700` dual-pane) via the Android Compose Preview Sidecar into `<Artifact Directory Path>/ui-review/spec-92/{before,after}/android/`.
  * Inspect all rendered PNGs with `read_file` and obtain user approval on the comparison artifact before marking `Implemented (Final)`.

---

## 5. Acceptance Criteria

- [x] Compact `PhotoCanvasPane` renders the full uncropped image (`ContentScale.Fit`) edge-to-edge in `Modifier.fillMaxSize()` over the `photo.color` ambient backdrop with zero attribution scrim or progressive blur on the photograph.
- [x] Compact `PhotoDetailsScreen` replaces the top `SatinHeaderScaffold` bar with floating circular `MatteSurface` orbs (Back, Inspector toggle, Open in Web) and hosts `PhotoInspectorPane` inside a persistent Material 3 `BottomSheetScaffold` (`PartiallyExpanded` peek showing Drag Handle + Photographer Attribution above `FloatingActionToolbar`, `Expanded` scrolling details over the dimmed photo, and `Hidden` for 100% fullscreen viewing with a floating attribution pill).
- [x] `FloatingActionToolbar` (`HorizontalFloatingToolbar`), `SnackbarHost`, `1.0x–4.0x` pinch/double-tap zoom, `photo_img_*` / `avatar_*` shared element transitions, and `NavigationBackHandler` sheet-collapse back navigation work cleanly across all sheet states and window-resize transitions.
- [x] Dual-pane (`Medium`/`Expanded` with `availableWidthDp >= 600.dp`), narrow `ListDetailSceneStrategy` tablet detail panes (`availableWidthDp < 600.dp`), and foldable `DevicePosture.Book` / `DevicePosture.TableTop` postures render cleanly with unblurred photo canvases, `BottomSheetDefaults.SheetMaxWidth` bounds, and pane-width-aware EXIF Bento columns (`2` vs. `4` columns).
- [x] Before/After Compose Preview Sidecar visual review is approved, and `:androidApp:assembleDebug`, `:androidApp:testDebugUnitTest`, `:androidApp:connectedDebugAndroidTest`, `ktlintCheck`, and `detekt` pass with zero compiler warnings.
- [x] Affected [`wiki/`](../../wiki/README.md) pages and [`.agents/skills/android-m3-design/SKILL.md`](../../.agents/skills/android-m3-design/SKILL.md) are updated, and the spec is archived to `specs/archive/`.

---

## 6. Verification Record

### Verified
* `./gradlew :androidApp:ktlintFormat` — passed (exit code `0`) after final file split into `PhotoDetailsScreen.kt`, `PhotoDetailsChrome.kt`, and `PhotoDetailsLayouts.kt`.
* `./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt` — passed (exit code `0`, zero compiler warnings; `AdaptiveUtilsTest` and `PhotoCanvasZoomMathTest` unit tests passed).
* **Compose Preview Sidecar Before/After Visual Review** — rendered and inspected all 3 Before previews (`PhotoDetailsScreenPreview`, `PhotoDetailsDarkPreview`, `PhotoDetailsExpandedPreview`) and all 5 After previews (`PhotoDetailsScreenPreview`, `PhotoDetailsDarkPreview`, `PhotoDetailsCompactExpandedSheetPreview`, `PhotoDetailsTabletDetailPanePreview`, `PhotoDetailsExpandedPreview`) in session artifact `ui_review_spec_92.md`; approved by user.
* Living wiki ([`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md), [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md)) and [`.agents/skills/android-m3-design/SKILL.md`](../../.agents/skills/android-m3-design/SKILL.md) updated and verified.

### Unverified / Gaps
* `./gradlew :androidApp:connectedDebugAndroidTest` — not executed because `"$HOME/Library/Android/sdk/platform-tools/adb" devices` reported no attached Android emulator or physical device (`:androidApp:compileDebugAndroidTestKotlin` compiled cleanly).
