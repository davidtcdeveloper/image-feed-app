---
name: ios-glass-design
description: >-
  Design and implement SwiftUI views for iOS and macOS following Apple HIG, GlassTheme
  design tokens, materials, detented sheets, background interactions, and sensory feedback.
---

# Apple HIG, Glass Design & SwiftUI Material System

## 1. Materials, Contrast & `SurfaceTokens` (`Matte → Satin → Float`)

Centralize all Apple surface tokens and modifiers in [`SurfaceTokens.swift`](../../../iosApp/iosApp/DesignSystem/SurfaceTokens.swift):
- **Prohibited**: Hardcoded dark fills (`#0F0F11`, `#1E1E24`), heavy opaque photo gradients (`black.opacity(0.85)`), stacked `.ultraThinMaterial`/`.thinMaterial` inside already-blurred sheets or over opaque canvases, inline `.overlay` strokes with hardcoded opacity gradients, and raw `.gray`/`.white` colors on Light/Dark adaptive views.
- **Tiered Selection**:
  - `.matteSurface()` / `.matteCapsule()` (zero blur): Mosaic, user, insights, and interior inspector cards.
  - `GlassStyle.lightweight`: High-frequency 120Hz masonry attribution pills (compact floating capsule, never full-width bottom scrim).
  - `.ultraThinMaterial` / `.thinMaterial`: Persistent floating bars and inspection sheets over imagery.
  - `.regularMaterial` / `.floatGlass(shape:)`: Modal navigation, context menus, and OS 26+ Liquid Glass floating controls.
  - `.thickMaterial` / `.ultraThickMaterial`: High-contrast base chrome.
- **Accessibility & Typography**: Honor `@Environment(\.accessibilityReduceTransparency)` and `colorSchemeContrast == .increased` via `GlassTheme` opaque fallbacks; use `.primary`/`.secondary`/`.tertiary` and `.glassVibrancy(...)`.

## 2. Container-Width Layout & Retina Scale

Never read `UIScreen.main.bounds.width` or `NSScreen.main?.frame.width` for grid columns or CDN image widths. Measure actual container geometry with `.measureContainerWidth($containerWidth)` and compute `pixelWidth = Int(containerPointWidth * AdaptiveLayoutHelper.displayScale())` (`UIScreen.main.scale` / `NSScreen.backingScaleFactor`) via [`AdaptiveLayoutHelper.swift`](../../../iosApp/iosApp/DesignSystem/AdaptiveLayoutHelper.swift).

Never place sibling or nested `LazyVStack` columns inside `HStack` for multi-column masonry grids; use [`PhotoMasonryGrid.swift`](../../../iosApp/iosApp/DesignSystem/PhotoMasonryGrid.swift) (`MasonryLayout` inside a single outer chunk `LazyVStack`), defer mounting columns until `containerWidth > 0`, scope selection-pill spring animations to the bar `HStack` (never unscoped `withAnimation` around grid updates), and gate pagination via `.onPaginationTrigger` (`index >= count - max(4, columnCount * 2)`).

## 3. Navigation Chrome & Satin Bars

- Never configure opaque `UITabBarAppearance` / `UINavigationBarAppearance`.
- **iOS 26+ (`#available(iOS 26.0, *)`)**: In [`PlatformNavigationShell.swift`](../../../iosApp/iosApp/Navigation/PlatformNavigationShell.swift), use native 4-tab `TabView` (`Tab(..., role: .search)` + `.tabBarMinimizeBehavior(.onScrollDown)`), driving `Tab`-root `.toolbarVisibility(..., for: .tabBar)` from `isCapsuleVisible`; never force `.toolbar(.visible, for: .tabBar)` or suppress `UITabBar` on root tabs (`adaptiveTabBarVisibility(hideOnModernOS:)`).
- **iOS 18–25**: Isolate `UITabBar` suppression, `CapsuleScrollCoordinator`, and `FloatingTabCapsule` behind `#unavailable(iOS 26)`.
- **macOS**: Expose `.search` in `NavigationSplitView` sidebar, route `⌘F` via `openRootSearch` / `searchFocusTrigger` (no nested search stacks), and keep category/search bars persistent.
- **Satin Edges & Toolbar Controls**: Never stack `.toolbarBackground(.visible, for: .navigationBar)` above `.safeAreaInset(edge: .top)`. Apply `.satinNavigationBar()` + `.satinScrollEdge()`, `.floatGlass(shape: Capsule())` (inside `.background` so child pills keep Light/Dark contrast), and `PlatformToolbarButton` in child `.toolbar` slots.

## 4. Motion, Zoom Transitions & Sensory Feedback

- Route pushes through `AppRoute` ([`NavigationContracts.swift`](../../../iosApp/iosApp/DesignSystem/NavigationContracts.swift)) + `.appNavigationDestinations(path:heroNamespace:)` ([`AppNavigationDestinations.swift`](../../../iosApp/iosApp/Navigation/AppNavigationDestinations.swift)), seeding `NavigationPreviewCache` via `@Environment(\.previewSeeder)` (`AppDependencies`).
- **iOS 18+ / macOS 15+**: Pair `.matchedTransitionSource(id:in:)` (`RoundedRectangle` clipShape, `photo-\(id)` + `user-\(username)` avoiding duplicate dual-pane IDs) with `.navigationTransition(.zoom(sourceID:in:))` on iOS, and use `NavigationStack` (`~250–300ms`) on macOS.
- **Effects & Haptics**: Use `.feedScrollTransition()`, `.symbolEffect(.bounce, value:)` on shuffle/downloads, `.contentTransition(.symbolEffect(.replace))` on stateful toggles, and `GlassEffectContainer` + `.glassEffectID` on co-located OS 26+ controls when `!accessibilityReduceTransparency`. Use `.sensoryFeedback(.impact(weight: .light) / .success, trigger:)` (never UIKit generators).

## 5. Photo Details, Detents & macOS Compile-Safety

- Canonical sheet/zoom pattern in [`PhotoDetailsView.swift`](../../../iosApp/iosApp/Features/Details/PhotoDetailsView.swift): `1.0x–4.0x` `MagnifyGesture` + clamped pan + `1.0x ↔ 2.5x` double-tap; compact detents `[.fraction(0.35), .fraction(0.70), .large]` with `.presentationBackgroundInteraction(.enabled(upThrough: .fraction(0.70)))`, `GlassTheme.highContrastScrimColor.opacity(0.82)` over `.regularMaterial` (WCAG AAA $\ge 7:1$), and auto-dismiss before pushing tags/profiles.
- On `horizontalSizeClass == .regular` or macOS, render side-by-side canvas + Matte inspector (`PhotoColorEngine` swatches + Full/RAW downloads); on macOS use `.toolbar` `PlatformToolbarButton` + `Escape` dismissal (no `.padding(.top, 60)` back overlays).
- **macOS Compile-Safety (`iosApp/iosApp` is shared with `macosApp`)**: Guard `#if os(iOS)` / `#if os(macOS)` around `UIScreen`, `UIImage`, `UIApplication`, `UIImpactFeedbackGenerator`, `presentationDetents`, `presentationBackgroundInteraction`, `navigationBarTitleDisplayMode`, `.topBarLeading`/`.topBarTrailing`, `textInputAutocapitalization`, `statusBarHidden`, and touch-only size-class checks (exemplar: [`AdaptiveLayoutHelper.swift`](../../../iosApp/iosApp/DesignSystem/AdaptiveLayoutHelper.swift)).

## 6. MVI ViewModel Lifecycle & Swift 6 Concurrency

Declare wrappers `@MainActor @Observable final class` with `@ObservationIgnored private nonisolated(unsafe)` handles (`viewModel` and `Task`), hydrate synchronously from `viewModel.state.value` in `init`, use `guard let self else { break }` inside `AsyncSequence` loops (never `continue`, see [`MviObservation.swift`](../../../iosApp/iosApp/Features/Common/MviObservation.swift)), guard UI-lock callbacks with `didComplete` + `defer`, and cancel/call `viewModel?.clear()` in `deinit` (exemplar: [`FavoritesViewModel.swift`](../../../iosApp/iosApp/Features/Favorites/FavoritesViewModel.swift)).
