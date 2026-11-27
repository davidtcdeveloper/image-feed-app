# Specification 92: Android Full-Screen Photo Details Canvas & Scroll-Over Inspector Sheet

**Status:** Draft

* **Depends On:** [Spec 82](archive/82_android_design_system_matte_and_adaptive_panes.md), [Spec 85](archive/85_android_satin_headers_and_shared_transitions.md), [Spec 86](archive/86_android_immersive_photo_details_and_zoom.md)
* **Reference Benchmark:** [`PhotoDetailsView.swift`](../iosApp/iosApp/PhotoDetailsView.swift) (`compactPhotoLayout`, `inspectorSheetContent`, `topOverlayControls`) & [`PhotoInspectorView.swift`](../iosApp/iosApp/PhotoInspectorView.swift)
* **Target Files:**
  * [`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt)
  * [`PhotoCanvasPane.kt`](../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoCanvasPane.kt)
  * [`PhotoInspectorPane.kt`](../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoInspectorPane.kt)
  * [`PhotoActionToolbar.kt`](../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoActionToolbar.kt)
  * [`SatinHeaderScaffold.kt`](../androidApp/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt)
  * [`UiPreviewFixtures.kt`](../androidApp/src/main/java/com/example/imagefeed/android/preview/UiPreviewFixtures.kt)
  * [`PhotoDetailsImmersiveTest.kt`](../androidApp/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt)
  * [`PhotoCanvasZoomMathTest.kt`](../androidApp/src/test/java/com/example/imagefeed/android/details/PhotoCanvasZoomMathTest.kt)

---

## 1. Overview & Problem Statement

On Android compact phones (`!isDualPane && posture !is DevicePosture.TableTop`), [`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt#L576-L627) currently leaves only a narrow horizontal strip of the photograph visible on initial load:

1. **Sequential `Column` Compression**: `PhotoDetailsContent` stacks `PhotoCanvasPane` above `PhotoInspectorPane` inside a single `Column(Modifier.verticalScroll(scrollState))`. Because [`PhotoCanvasPane.kt`](../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoCanvasPane.kt#L270-L273) clamps compact height via `.aspectRatio(aspectRatio.coerceIn(0.6f, 1.8f))` and renders with `ContentScale.Crop`, landscape and square photos are bounded to ~230–275dp (~26–31% of a 892dp viewport) while inspector content immediately occupies the lower ~70%.
2. **Double Edge Occlusion on the Image**: [`SatinHeaderScaffold.kt`](../androidApp/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt#L152-L222) applies `satinProgressiveBlur` (`16.dp` blur + `SATIN_SCRIM_TOP_ALPHA = 0.86f`) over the top ~104dp of the photo, and `CompactAttributionOverlay` (`PhotoCanvasPane.kt`) applies `attributionBottomProgressiveBlur` (`14.dp` blur + `0.84f`/`0.96f` `surface` scrim) over the bottom ~96dp. Together, they obscure most of the already-cropped image.
3. **Cropping vs. Full-Image Framing**: Unlike iOS [`compactPhotoLayout`](../iosApp/iosApp/PhotoDetailsView.swift#L424-L467) (which displays the full uncropped photo edge-to-edge with `ContentScale.Fit` semantics behind a non-modal detented sheet and floating orb buttons), Android crops panoramas/portraits and embeds the attribution scrim directly onto the image.

**Goal:** Redesign the Android **compact** Photo Details layout using Material 3 Expressive primitives so the uncropped photo renders edge-to-edge in almost full screen (~75%+ visible at rest, 100% when the sheet is collapsed/hidden) while the inspector details scroll smoothly **over** the image inside a persistent `BottomSheetScaffold`.

---

## 2. Technical Architecture & Design

### Workstream A: Full-Screen Uncropped `PhotoCanvasPane` (Zero Image Occlusion)

1. **Full-Viewport `ContentScale.Fit` on Compact Phones ([`PhotoCanvasPane.kt`](../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoCanvasPane.kt))**:
   * Replace the compact `.aspectRatio(aspectRatio.coerceIn(COMPACT_MIN_ASPECT_RATIO, COMPACT_MAX_ASPECT_RATIO))` + `ContentScale.Crop` branch with `Modifier.fillMaxSize()` and `ContentScale.Fit` across **both** compact and dual-pane modes, matching [`zoomablePhotoCanvas`](../iosApp/iosApp/PhotoDetailsView.swift#L441-L467).
   * Keep the `photo.color` ambient gradient backdrop (`derivePhotoAmbientTint` → `surfaceContainerLowest`) filling the full edge-to-edge canvas behind letterboxed edges.
   * **Retire Photo-Surface Attribution & Blur on Compact**: Remove `CompactAttributionOverlay` and `Modifier.attributionBottomProgressiveBlur` from `PhotoCanvasPane`, as well as dead aspect-clamping constants (`COMPACT_MIN_ASPECT_RATIO`, `COMPACT_MAX_ASPECT_RATIO`). Photographer attribution moves into the inspector sheet header (Workstream B) and a fallback floating pill when the sheet is hidden, keeping 100% of the photograph sharp and unblurred.
   * **Retain Shared API 33+ Blur Gate Coverage**: Move or alias `canApplyProgressiveBlur` into [`SatinHeaderScaffold.kt`](../androidApp/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt) (which already implements the identical API 33+ / `!isInspection` / `!reducedMotion` check) and keep [`PhotoCanvasZoomMathTest.kt`](../androidApp/src/test/java/com/example/imagefeed/android/details/PhotoCanvasZoomMathTest.kt) testing it without leaving dead code in `PhotoCanvasPane.kt`.
2. **Sharp High-Resolution Image Sizing & Zoom Interaction**:
   * In [`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt#L401-L430), compute `imageWidthPx` using `availableWidthDp` and `availableHeightDp` (`maxOf(widthPx, (heightPx * aspectRatio).roundToInt())` for `ContentScale.Fit`) so wide or tall images stay crisp across `1.0x–4.0x` pinch zoom and `2.5x` double-tap zoom.
   * Keep `transformable(state = transformState, canPan = { scale > MIN_ZOOM_SCALE + ZOOM_EPSILON })` and `detectTapGestures(onDoubleTap = ...)` on `PhotoCanvasPane`. Add an optional `onTap: (() -> Unit)? = null` callback to `detectTapGestures` so single-tapping the compact photo canvas toggles the inspector sheet between `PartiallyExpanded` and `Hidden` (full-bleed gallery view).
   * Preserve `sharedElement(key = "photo_img_${photo.id}")` on the `Image` composable so Navigation 3 hero transitions land directly on the full-screen canvas.

### Workstream B: Compact `BottomSheetScaffold` & Floating Top Chrome

1. **Replace Compact `SatinHeaderScaffold` Over Photo with Floating Matte Top Orbs ([`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt))**:
   * Do **not** wrap compact `PhotoDetailsScreen` in `SatinHeaderScaffold` (whose top progressive blur and `0.86f` scrim obscure the upper ~104dp of the photograph).
   * Instead, for compact loading, error, and loaded states, render a lightweight edge-to-edge top control row (`statusBarsPadding()`, `padding(horizontal = 16.dp, vertical = 8.dp)`) featuring circular `40.dp` `MatteSurface` / `Surface` icon orbs (`CircleShape`, `SurfaceTokens.matteScrimPillColor()`, `SurfaceTokens.matteBorder()`):
     * **Start:** Back orb (`Icons.AutoMirrored.Filled.ArrowBack`, `R.string.content_desc_back`).
     * **End cluster (`Arrangement.spacedBy(8.dp)`):**
       * **Inspector Toggle orb** (`Icons.Filled.Info` when sheet is visible / `Icons.Outlined.Info` when hidden, `R.string.details_action_inspect_accessibility`), toggling `SheetValue.Hidden` ↔ `SheetValue.PartiallyExpanded` (and collapsing `Expanded` → `PartiallyExpanded` if tapped while expanded, or expanding/collapsing predictably).
       * **Open in Web orb** (`Icons.AutoMirrored.Filled.OpenInNew`, `R.string.details_action_open_web`).
   * **Optional Top Gradient Scrim**: Avoid heavy blur over the photo; at most apply a very light `0.dp`–`48.dp` status-bar contrast scrim (`0.28f` → `Color.Transparent`) if needed for system status bar icon legibility, or rely on edge-to-edge system bar scrims + orb surfaces.
2. **Material 3 Persistent `BottomSheetScaffold` for Scroll-Over Details**:
   * Wrap the compact `PhotoDetailsContent` inside Material 3 **`BottomSheetScaffold`** (`@OptIn(ExperimentalMaterial3Api::class)`):
     * `scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded, skipHiddenState = false))`
     * `sheetShape`: Top-rounded `MaterialTheme.shapes.extraLarge` (`28.dp` top corners, `0.dp` bottom corners).
     * `sheetContainerColor`: `MaterialTheme.colorScheme.surfaceContainerLow` (opaque Matte tonal surface, `sheetTonalElevation = 0.dp`, `sheetShadowElevation = 4.dp`, zero live backdrop blur for smooth 120fps drag/scroll).
     * `sheetDragHandle`: `{ BottomSheetDefaults.DragHandle() }`.
     * `sheetPeekHeight`: Sized deterministically as `dragHandleHeight + photographerHeaderHeight + toolbarClearance + bottomInsetPadding` (approx. `196.dp + bottomInsetPadding`, clamped/verified against `FLOATING_TOOLBAR_SNACKBAR_CLEARANCE` + drag handle + photographer card) so the **Drag Handle** and **Photographer Attribution Card** sit cleanly **above** `FloatingActionToolbar` at rest while leaving **~75%+ of the viewport** open for the photo.
   * **Progressive Backdrop Dim Behind Expanded Sheet**:
     * In the background `Box` wrapping `PhotoCanvasPane`, read the sheet's vertical offset (`sheetState.requireOffset()` inside a draw/graphicsLayer phase or `derivedStateOf` guarded against unmeasured layout) to interpolate a subtle dark/surface scrim (`0f` at `PartiallyExpanded`/`Hidden` up to `0.45f` at `Expanded`) over the photo canvas as the sheet slides up, giving high-contrast visual separation as details scroll over the image without re-composing `PhotoCanvasPane`.
   * **Sheet Top Clearance & Scrolling Content**:
     * Cap the `sheetContent` container height (or apply top margin/padding beneath the top orb row via `statusBarsPadding() + 56.dp` on the `BottomSheetScaffold` outer sheet slot or `sheetMaxWidth`) so when `SheetValue.Expanded`, the sheet docks cleanly below the floating Back / Info / Open-in-Web orbs instead of covering them.
     * Inside `sheetContent`, host `PhotoInspectorPane` inside a `Column(Modifier.fillMaxWidth().verticalScroll(inspectorScrollState))` with `showPhotographerHeader = true` and `enableAvatarSharedElement = true` (preserving `sharedElement("avatar_${photo.user.username}")` into `UserProfileScreen`), plus `Spacer(Modifier.height(84.dp + bottomInsetPadding))` at the bottom so tags clear `FloatingActionToolbar`.
     * Attach `Modifier.nestedScroll(toolbarScrollBehavior)` to the sheet's scrollable container so scrolling inside the expanded inspector collapses `FloatingActionToolbar` out of the way and reveals it on scroll up.
   * **Hidden-State Attribution Pill (`ADR-02` Compliance)**:
     * When `bottomSheetState.targetValue == SheetValue.Hidden` (sheet dismissed via downward drag, photo tap, or Info orb), show a compact floating `MatteSurface` attribution pill (`CircleShape`, `SurfaceTokens.matteScrimPillColor()`, `SurfaceTokens.matteBorder()`) anchored cleanly above `FloatingActionToolbar` (`Alignment.BottomCenter` or `BottomStart` with `bottom = bottomInsetPadding + FloatingToolbarDefaults.ScreenOffset + 72.dp`) via `AnimatedVisibility`, ensuring photographer attribution and profile navigation remain accessible in 100% fullscreen mode.
   * **Predictive Back / Sheet Collapse (`NavigationBackHandler`)**:
     * When `bottomSheetState.currentValue == SheetValue.Expanded`, intercept system Back via `NavigationBackHandler` (`androidx.navigationevent.compose`) to animate the sheet back to `SheetValue.PartiallyExpanded`. When `PartiallyExpanded` or `Hidden`, system Back pops the navigation route immediately via `onBack`.
3. **Preserve Dual-Pane & Foldable TableTop Layouts**:
   * Keep `DevicePosture.TableTop` (50/50 vertical split) and `isDualPane` (58%/42% horizontal split with `DualPaneAttributionOverlay`, `PhotoInspectorPane(showPhotographerHeader = true)`, and `SatinHeaderScaffold` over the dual-pane layout) unchanged in structure, scoping `SatinHeaderScaffold` strictly to the dual-pane / TableTop / loading-error branches (or scoping `satinProgressiveBlur` strictly to the dual-pane inspector pane so the left `PhotoCanvasPane` stays sharp there too).
   * Preserve `PhotoDetailsScreen` public composable signatures expected by [`NavigationSections.kt`](../androidApp/src/main/java/com/example/imagefeed/android/navigation/NavigationSections.kt#L255-L272).

### Workstream C: `FloatingActionToolbar` & `SnackbarHost` Coordination

1. **Docked `HorizontalFloatingToolbar` Across Sheet States ([`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt), [`PhotoActionToolbar.kt`](../androidApp/src/main/java/com/example/imagefeed/android/details/PhotoActionToolbar.kt))**:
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
  * [`wiki/design-systems-and-navigation.md`](../wiki/design-systems-and-navigation.md) — Update §1 (`Immersive Photo Details, Compact Zoom & Floating Toolbar`) to document the full-screen `ContentScale.Fit` compact canvas, floating circular top orbs, persistent `BottomSheetScaffold` inspector, and hidden-state attribution pill.
  * [`wiki/performance-and-memory.md`](../wiki/performance-and-memory.md) — Update progressive blur inventory after retiring `attributionBottomProgressiveBlur` on compact `PhotoCanvasPane`.
* **Skill & Guideline Impact**:
  * [`.agents/skills/android-m3-design/SKILL.md`](../.agents/skills/android-m3-design/SKILL.md) — Update §2 & §4 (`Dual-Pane & Full-Canvas Detail Views`) to reflect compact full-screen `ContentScale.Fit` `PhotoCanvasPane`, floating Matte top orbs, and `BottomSheetScaffold` scroll-over inspector sheet.

---

## 4. Verification & UI Visual Review Plan

* **Build, Unit Tests & Linters** (per [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md)):
  ```bash
  ./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt
  ./gradlew :androidApp:connectedDebugAndroidTest
  ```
* **Preview & Automated UI Test Updates**:
  * Update [`UiPreviewFixtures.kt`](../androidApp/src/main/java/com/example/imagefeed/android/preview/UiPreviewFixtures.kt) (`PhotoCanvasPaneCompactPreview`) and [`PhotoDetailsScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/PhotoDetailsScreen.kt) previews (`PhotoDetailsScreenPreview`, `PhotoDetailsDarkPreview`, `PhotoDetailsExpandedPreview`, plus an expanded-sheet compact preview).
  * Update [`PhotoDetailsImmersiveTest.kt`](../androidApp/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt):
    * Assert compact `PhotoCanvasPane` (`PHOTO_CANVAS_IMAGE_TAG`) fills the full-screen canvas (`height >= 80%` of viewport) unobstructed at rest.
    * Assert photographer attribution is displayed in the peek sheet above `FloatingActionToolbar` (`PHOTO_TOOLBAR_TAG`), and `HorizontalFloatingToolbar` height remains `<= 80.dp`.
    * Assert compact top orbs (Back, Inspect Details, Open in Web) are displayed and tapping Inspect Details toggles sheet visibility (revealing fallback attribution pill when hidden).
    * Assert pinch/double-tap zoom on `PHOTO_CANVAS_IMAGE_TAG` works directly above the peek sheet, and `PhotoCanvasPane` still yields vertical scroll at `1.0x` when embedded in a scrollable parent.
* **Mandatory Before / After UI Visual Review** (per [`.agents/skills/ui-visual-review/SKILL.md`](../.agents/skills/ui-visual-review/SKILL.md)):
  * Render `PhotoDetailsScreenPreview` (Compact Light, peek sheet), `PhotoDetailsDarkPreview` (Compact Dark, peek sheet), compact expanded-sheet preview, and `PhotoDetailsExpandedPreview` (`900×700` dual-pane) via the Android Compose Preview Sidecar into `<Artifact Directory Path>/ui-review/spec-92/{before,after}/android/`.
  * Inspect all rendered PNGs with `read_file` and obtain user approval on the comparison artifact before marking `Implemented (Final)`.

---

## 5. Acceptance Criteria

- [ ] Compact `PhotoCanvasPane` renders the full uncropped image (`ContentScale.Fit`) edge-to-edge in `Modifier.fillMaxSize()` over the `photo.color` ambient backdrop with zero attribution scrim or progressive blur on the photograph.
- [ ] Compact `PhotoDetailsScreen` replaces the top `SatinHeaderScaffold` bar with floating circular `MatteSurface` orbs (Back, Inspector toggle, Open in Web) and hosts `PhotoInspectorPane` inside a persistent Material 3 `BottomSheetScaffold` (`PartiallyExpanded` peek showing Drag Handle + Photographer Attribution above `FloatingActionToolbar`, `Expanded` scrolling details over the dimmed photo, and `Hidden` for 100% fullscreen viewing with a floating attribution pill).
- [ ] `FloatingActionToolbar` (`HorizontalFloatingToolbar`), `SnackbarHost`, `1.0x–4.0x` pinch/double-tap zoom, `photo_img_*` / `avatar_*` shared element transitions, and `NavigationBackHandler` sheet-collapse back navigation work cleanly across all sheet states.
- [ ] Dual-pane (`Medium`/`Expanded`) and foldable `DevicePosture.TableTop` layouts continue to render without regression.
- [ ] Before/After Compose Preview Sidecar visual review is approved, and `:androidApp:assembleDebug`, `:androidApp:testDebugUnitTest`, `:androidApp:connectedDebugAndroidTest`, `ktlintCheck`, and `detekt` pass with zero compiler warnings.
- [ ] Affected [`wiki/`](../wiki/README.md) pages and [`.agents/skills/android-m3-design/SKILL.md`](../.agents/skills/android-m3-design/SKILL.md) are updated, and the spec is archived to `specs/archive/`.

---

## 6. Verification Record

*(To be populated during implementation.)*

### Verified
* *(Pending implementation)*

### Unverified / Gaps
* *(Pending implementation)*
