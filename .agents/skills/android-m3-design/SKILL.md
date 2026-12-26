---
name: android-m3-design
description: >-
  Design and implement Jetpack Compose UI for Android following Material 3 guidelines,
  design tokens, Jetpack Navigation 3, adaptive layouts, predictive back animations, and Glance home screen widgets.
---

# Android Material 3, Navigation 3 & Adaptive UI

## 1. Design Tokens & `designsystem/` (`Matte → Satin → Float`)

Reference `MaterialTheme` tokens exclusively—raw color literals (`Color(0xFF...)`, `Color.White`), hardcoded `sp` font sizes, and arbitrary corner `dp` radii are prohibited (only domain content colors such as Unsplash photo colors/metadata tags are exempt):
- **Surfaces**: `surface` (root canvas), `surfaceContainerLowest` (recessed behind nested cards), `surfaceContainerLow` (secondary canvas), `surfaceContainer` (cards), `surfaceContainerHigh` (sheets/dialogs), `surfaceContainerHighest` (inputs/search/chips).
- **Matte** ([`SurfaceTokens.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/designsystem/SurfaceTokens.kt)): Use `MatteSurface` / `SurfaceTokens` with zero live backdrop blur on masonry cards, inspector panels, and discovery tiles; photo cards use a compact Matte corner attribution capsule, never full-width bottom scrims.
- **Satin** ([`SatinHeaderScaffold.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/designsystem/SatinHeaderScaffold.kt)): Pass measured header height into grid/inspector `contentPadding` (`SatinPullToRefreshBox`), and gate Compose 1.13 `BlurRadiusSpec` modifiers (`satinProgressiveBlur` via `canApplyProgressiveBlur`) on `Build.VERSION.SDK_INT >= TIRAMISU`, normal motion scale, and `!LocalInspectionMode.current`, degrading to tonal `surface` scrims on API 29–32.
- **Shared Transitions**: Provide `LocalAppSharedTransition` (`ProvideAppSharedTransition`) and `SatinOcclusionController` (drops Satin blur when a returning card overlaps the header, feathering back over `450–650ms`) instead of threading transition scopes as parameters.
- **Typography & Shapes**: Use `MaterialTheme.typography.*` and `MaterialTheme.shapes.*` (`extraSmall` `4dp` → `extraLarge` `28dp`). Restrict `PolygonShape` / `MorphPolygonShape` ([`ExpressiveShapes.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/designsystem/ExpressiveShapes.kt)) to micro-controls, badges, and empty-state backdrops—never clip photographs into polygons.

## 2. Components & Motion

- **Theme & Springs**: Wrap root UI in `MaterialExpressiveTheme` ([`Theme.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/theme/Theme.kt)) with `MotionScheme.expressive()`; drive animations via `MaterialTheme.motionScheme` springs rather than fixed tweens.
- **M3 Primitives**: Use official `FilterChip` / `SuggestionChip` / `AssistChip` / `InputChip` or `ConnectedToggleGroup` (never custom clickable `Box` tags), `ExpressiveLoadingIndicator` / `ExpressiveWavyProgressIndicator` (not `CircularProgressIndicator`), `PullToRefreshBox`, `FilledTonalButton` / `Button`, M3 `Card` variants, and `HorizontalFloatingToolbar` (`exitAlwaysScrollBehavior` + `vibrantFloatingToolbarColors()`).
- **Search Bars**: Use `SearchBar` / `DockedSearchBar` with `TextFieldState`-backed `SearchBarDefaults.InputField` (avoid deprecated value-based overloads). Inside `SatinHeaderScaffold`, apply `windowInsetsPadding(SearchBarDefaults.windowInsets)` (and `consumeWindowInsets(WindowInsetsSides.Start)` on rail sibling `Scaffold`s) with `widthIn(max = 720.dp)` + `fillMaxWidth()` `InputField` parity.

## 3. Jetpack Navigation 3

Use `androidx.navigation3` exclusively (Navigation 2 `NavController`/`NavHost` is prohibited):
- **Back Stacks**: Drive navigation via immutable `NavBackStack<NavKey>` with independent per-tab stacks and Exit Through Home in [`Navigator.kt`](../../../androidApp/src/main/java/com/example/imagefeed/android/navigation/Navigator.kt).
- **Entry Lifecycle**: Equip `NavDisplay` with `rememberViewModelStoreNavEntryDecorator()` and `rememberSaveableStateHolderNavEntryDecorator()`, scoping ViewModels with `viewModel(key = ...)`.
- **Predictive Back**: Enable `android:enableOnBackInvokedCallback="true"` in `AndroidManifest.xml` and intercept sub-component back (e.g., active search) with `NavigationBackHandler` + `rememberNavigationEventState`.
- **Transitions & Seeding**: Wrap navigation in `SharedTransitionLayout` + `LocalAppSharedTransition`, gate `sharedElement` (`photo_img_${photo.id}`, `avatar_${username}`) with `isTransitionSource`, and seed `NavigationPreviewCache` via `MetroHelper` before detail/profile pushes.

## 4. Adaptive Panes, Details & Sensory Experience

- **Chrome**: `Compact` (< 600dp) uses floating tonal `ShortNavigationBar`; `Medium` (600–839dp) & `Expanded` ($\ge$ 840dp) switch to collapsible `WideNavigationRail` with safe-drawing insets.
- **Pane-Aware Grids**: Compute columns and Retina CDN widths via [`AdaptiveUtils.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/adaptive/AdaptiveUtils.kt) (`LocalPaneWidthDp` via `ProvidePaneWidth`); use non-lazy Compose 1.13 `Grid` / `FlexBox` for bounded EXIF, topic, and tag clusters.
- **Details & Postures**: Float `MatteSurface` circular top orbs (zero `SatinHeaderScaffold` blur over photos) above a full-viewport `ContentScale.Fit` `PhotoCanvasPane` (`1.0x–4.0x` `transformable` pinch/pan + `1.0x ↔ 2.5x` double-tap zoom). On compact phones and narrow `ListDetailSceneStrategy` detail panes (`< 600dp`), host `PhotoInspectorPane` inside a persistent M3 `BottomSheetScaffold` (`rememberBottomSheetState`, `NavigationBackHandler` collapse when `Expanded`, draw-phase backdrop dim, `HiddenAttributionPill` when `Hidden`); on Medium/Expanded (`>= 600dp`), `Book`, and `TableTop` postures, render dual-pane/hinge splits with `BoxWithConstraints` + `computeExifGridColumns` EXIF columns.
- **Edge-to-Edge, Theme & Haptics**: Call `enableEdgeToEdge()`, respect `WindowInsets.safeDrawing`, support `isSystemInDarkTheme()` + dynamic color (WCAG AA), and trigger `LocalHapticFeedback` only on explicit actions (never passive scroll).

## 5. Glance Home Screen Widgets (API 37)

Follow `glance-appwidget-updates-and-memory` and `glance-canonical-layouts` (exemplar: [`DailyPhotoGlanceWidget.kt`](../../../androidApp/src/main/java/com/example/imagefeed/android/widget/DailyPhotoGlanceWidget.kt)):
- **Memory Cap & Decode Hoisting**: Downsample bitmaps to widget dimensions (`RGB_565` photos, `ALPHA_8` masks) within the Android 17 `RemoteViews` cap (`6 * width * height` bytes per `appWidgetId`, divided by distinct bitmaps). Decode shared bitmaps once in `provideGlance` before `provideContent` (never per size bucket inside `provideContent` under `SizeMode.Responsive` or `SizeMode.Exact`) and pass in-memory `androidx.glance.ImageProvider(bitmap)` over `FileProvider` `content://` URIs.
- **State Push & Fallbacks**: Call `GlanceAppWidget.update(context, glanceId)` or `updateAll(context)` immediately after `updateAppWidgetState` (DataStore writes alone do not recompose), and override `onCompositionError` with a zero-bitmap text-only `RemoteViews` fallback.
- **Actions, Sync & R8**: Keep `ActionCallback` classes public and zero-argument (pass data via `ActionParameters.Key` and keep public `<init>()` in [`proguard-rules.pro`](../../../androidApp/proguard-rules.pro)); schedule periodic refreshes with `WorkManager` `enqueueUniquePeriodicWork` (never `startForegroundService` or `AlarmManager.setAndAllowWhileIdle`).
- **Canonical Layouts & Theming**: Follow `glance-canonical-layouts` (`SizeMode.Exact` + full-bleed/scrim patterns) for standard widget templates, use `GlanceModifier.background(Color)` for solid fills and `androidx.glance.unit.ColorProvider` / `androidx.glance.color.ColorProvider(day, night)` for themed elements, and never bundle dual light/dark `ARGB_8888` bitmaps.
