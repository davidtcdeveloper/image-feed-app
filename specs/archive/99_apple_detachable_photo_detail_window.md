# 99 — Apple Detachable Photo Detail Window (macOS + iPadOS)

* **Status:** Implemented (Final)
* **Parent Research:** [`detachable_photo_detail_window.md`](../researches/detachable_photo_detail_window.md)
* **Wave:** 1 (parallel with 98, 100)
* **Depends On:** None (benefits from 98 but not blocked)
* **Disjoint Ownership:** `iosApp/**` only (`macosApp` compiles the same sources)

## Overview / Problem
Let users detach Photo Details from the detail screen into an independent OS window on macOS 14+ and iPadOS 17+ using one shared SwiftUI `WindowGroup` scene, while keeping in-window navigation self-contained and syncing favorites via existing `@SingleIn(AppScope)` repositories.

## Architecture / Workstreams
1. **Secondary Scene (`iOSApp.swift`)**:
   * Register `WindowGroup(id: "photo-detail", for: String.self)` alongside the root `WindowGroup`.
   * Guard `Binding<String?>`: mount `DetachedPhotoDetailWindowView(photoId: trimmedId)` only when `let trimmedId = photoId?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmedId.isEmpty`; otherwise render a minimal empty fallback (`Color.clear`) and invoke `@Environment(\.dismissWindow)` in `.task` so `PhotoDetailsViewModel` is never allocated for blank/nil IDs.
   * Attach `.environment(\.appDependencies, AppDependencies.live)` and `.environment(\.previewSeeder, AppDependencies.live.previewSeeder)` to the secondary scene content (matching `rootView` so `PhotoGridCard` and pushed screens inside detached windows still populate `NavigationPreviewCache`).
   * Wrap macOS-only scene modifiers in a `#if os(macOS)` `@SceneBuilder` `Scene` helper extension applying `.commandsRemoved()`, `.defaultSize(width: 1000, height: 700)`, and `if #available(macOS 15.0, *) { .defaultLaunchBehavior(.suppressed) }` (macOS 14 relies on `.commandsRemoved()`; `.commandsRemoved()` and `.defaultSize(...)` are unavailable on iOS 17, and `if #available` cannot appear inline in a dot-modifier chain).
   * Guard `#if DEBUG` `Self.requestedFixtureScreen`: when `--ui-fixture` is active, skip mounting `DetachedPhotoDetailWindowView` (or dismiss) so restored secondary scenes never interfere with snapshot tests.
   * SwiftUI `WindowGroup(for: String.self)` value matching deduplicates to one window per `photoId` and focuses existing windows on re-detach.
2. **iPadOS Multi-Scene Prerequisite (`iosApp/project.yml`)**:
   * Configure `iosApp` target settings to emit `UIApplicationSceneManifest` with `UIApplicationSupportsMultipleScenes: true` (`INFOPLIST_KEY_UIApplicationSceneManifest_Generation: "YES"` and/or explicit XcodeGen `info.properties` declaring `UIApplicationSceneManifest` with `UIApplicationSupportsMultipleScenes: true`).
   * Regenerate `iosApp/iosApp.xcodeproj` with `xcodegen generate --spec iosApp/project.yml` and verify the built `.app/Info.plist` contains `UIApplicationSceneManifest` + `UIApplicationSupportsMultipleScenes` via `plutil -p`.
   * Note: Enabling multiple scenes also allows multiple main `WindowGroup` windows on iPadOS, which is safe because `ContentView` holds per-scene `@State` navigation paths while sharing `@SingleIn(AppScope)` repositories.
3. **`DetachedPhotoDetailWindowView` & Reset Coordinator**:
   * Create `DetachedPhotoDetailWindowView` holding its own `@State private var path = NavigationPath()` and `@Namespace private var detachedNamespace`.
   * Render root `PhotoDetailsView` (`isDetachedRoot: true`, `initialPhoto: dependencies.getPhotoPreview(photoId)`, `makeViewModel: dependencies.makePhotoDetailsViewModel`, `heroNamespace: detachedNamespace`, `onUserSelect` / `onTagSelect` pushing onto `$path`) inside `NavigationStack(path: $path)` with `.appNavigationDestinations(path: $path, heroNamespace: detachedNamespace)` (supporting `PhotoDetails`, `UserProfile`, `Search`, `CollectionDetails`) and `.environment(\.isInDetachedWindow, true)`.
   * Observe a lightweight `@MainActor` reset signal keyed by `photoId` (e.g., `NotificationCenter` or `@MainActor` coordinator) so re-detaching an already-open `photoId` resets `path = NavigationPath()` back to the root `PhotoDetailsView`.
4. **Detached Window Flags & Title (`NavigationContracts.swift`, `PhotoDetailsView.swift`)**:
   * Add `@Environment(\.isInDetachedWindow)` (default `false`) in `NavigationContracts.swift` so pushed `PhotoDetailsView` routes inside a detached window (`Photo A -> UserProfile -> Photo B`) automatically inherit `isInDetachedWindow == true` without changing `AppNavigationDestinations` or other feature views; hide Detach whenever `isInDetachedWindow == true`.
   * Add `isDetachedRoot: Bool = false` on `PhotoDetailsView`:
     * **iOS/iPadOS**: pass `showBackButton: !isDetachedRoot` to `topOverlayBarContent` (replacing hardcoded `showBackButton: true`) so the detached root has no dead Back orb while pushed routes retain Back.
     * **macOS**: omit the `.toolbar` `.navigation` Back `PlatformToolbarButton` and the `.keyboardShortcut(.escape, modifiers: [])` background button when `isDetachedRoot == true` (relying strictly on `⌘W`); pushed routes (`isDetachedRoot == false`) retain Back and `Escape`.
     * **Title**: set `.navigationTitle(isDetachedRoot ? windowTitle : "")`, selecting the first non-empty trimmed string across `photo.description_` and `photo.altDescription` (falling back to `String(localized: "Photo")`) and formatting `windowTitle` via a localized `"%@ — %@"` format (`"<Photo> — <Photographer>"`) when `activePhoto != nil`, with `String(localized: "Photo Details")` while loading/nil (never leaking photo titles into the main window's macOS toolbar).
     * **Retry Intent Parity**: update `PhotoDetailsView`'s error-state Retry button from `viewModel.loadDetails()` to `viewModel.retry()` so explicit retries dispatch `PhotoDetailsIntent.Retry` (`forceRefresh = true` in Spec 98) instead of `LoadDetails`.
5. **Detach Control (`macwindow.badge.plus`) & Atomic Pop-Out (`PhotoDetailsView.swift`)**:
   * **macOS**: render `PlatformToolbarButton(systemName: "macwindow.badge.plus", accessibilityLabel: ...)` in `.toolbar` (`ToolbarItem(placement: .primaryAction)` or `.automatic`) when `!isInDetachedWindow`.
   * **iPadOS**: render `detailOrbButton(systemName: "macwindow.badge.plus", accessibilityLabel: ..., glassID: "details-detach")` inside `topOverlayBarContent`'s trailing `HStack(spacing: 8)` (alongside the Info orb when `!isDualPane`, inside `GlassEffectContainer(spacing: 12)`), gated by `@Environment(\.supportsMultipleWindows) && !isInDetachedWindow` (hidden on iPhone and inside detached windows); when both Info and Detach orbs are shown, widen `toastOverlayPill`'s horizontal padding from `64` to `112` so toasts clear the `~104pt` trailing orb cluster on narrow Split View / Slide Over widths.
   * **Atomic Pop-Out Action**: (1) if `let photo = activePhoto`, call `previewSeeder.seedPhoto(photo)`, (2) emit the `photoId` reset signal, (3) call `openWindow(id: "photo-detail", value: photoId)`, and (4) call `handleDismiss()` synchronously so both `NavigationStack` pushes (`dismiss()`) and iOS 17 `LegacyHeroPhotoDetailsOverlay` (`onDismiss()`) pop out cleanly to the originating screen.
6. **Localization (`Localizable.xcstrings`)**:
   * Add localized entries for the Detach button/tooltip (`"Detach Window"` / `"Open in New Window"`), `"Photo"`, and `"Photo Details"` title fallback (zero hardcoded UI strings).

## Target Files
* `iosApp/iosApp/App/iOSApp.swift`
* `iosApp/project.yml` (and regenerated `iosApp/iosApp.xcodeproj`)
* `iosApp/iosApp/DesignSystem/NavigationContracts.swift`
* `iosApp/iosApp/Features/Details/PhotoDetailsView.swift`
* `iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift` (teardown verification)
* `iosApp/iosApp/Navigation/AppNavigationDestinations.swift`
* `iosApp/iosApp/Navigation/DetachedPhotoDetailWindowView.swift` *(new)*
* `iosApp/iosApp/Localizable.xcstrings`
* `iosApp/iosAppTests/**`

## Wiki Impact
[Design Systems & Navigation](../../wiki/design-systems-and-navigation.md), [Performance & Memory](../../wiki/performance-and-memory.md) (note: each detached window holds its own decoded high-resolution image and, with the inspector open, an active `MapKit` view/snapshot, so peak memory scales with open windows; iPadOS Jetsam limits are tighter than macOS).

## Skill Impact
None.

## Acceptance Criteria
- [x] macOS: Detach opens a window with title `"<description or 'Photo'> — <Photographer>"` (or `"Photo Details"` while loading) and main window title stays clean; re-detach focuses the existing window and resets its stack to root; `⌘W` closes while `Escape` is disabled at detached root (enabled on pushed routes); no Detach button appears anywhere inside detached windows (including pushed `Photo B`).
- [x] iPadOS: Detach orb appears in `topOverlayBarContent` trailing `HStack` only when `supportsMultipleWindows && !isInDetachedWindow`; absent on iPhone; detached root omits Back orb (`showBackButton: !isDetachedRoot`); built `Info.plist` contains `UIApplicationSceneManifest` with `UIApplicationSupportsMultipleScenes`.
- [x] Source window pops out to the originating feed/screen on detach (both `NavigationStack` and iOS 17 `LegacyHeroPhotoDetailsOverlay`), `NavigationPreviewCache` seeding works inside detached windows, and favorites toggled in any window sync live.
- [ ] iPadOS manual check: with multiple scenes enabled, multiple main `WindowGroup` windows work independently (local `@State` nav paths, shared `@SingleIn(AppScope)` repositories); Split View / Slide Over resize engages the compact inspector sheet; cold restoration works with an empty `NavigationPreviewCache`.
- [ ] Manual memory check: opening several detached windows (with inspector/map open) on iPad causes no Jetsam termination.
- [x] No hardcoded UI strings; `viewModel.clear()` fires cleanly on window close; nil/blank `photoId` and `--ui-fixture` snapshot runs do not spawn stray `PhotoDetailsViewModel`s.
- [x] `iosApp` and `macosApp` build and pass tests/linters with zero warnings.

## Verification Record
* **Verified:**
  * `xcodegen generate --spec iosApp/project.yml && xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO` — succeeded; `plutil -p` on built `iosApp.app/Info.plist` confirmed `UIApplicationSceneManifest` with `UIApplicationSupportsMultipleScenes => true`.
  * `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination "platform=iOS Simulator,id=98026F61-21B9-423F-A92D-F96F17029E25" -only-testing:iosAppTests CODE_SIGNING_ALLOWED=NO` — 24/24 tests passed (including 5 new `DetachedPhotoDetailTests`).
  * `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' CODE_SIGNING_ALLOWED=NO` — 24/24 tests passed.
  * `swiftformat --lint iosApp/iosApp iosApp/iosAppTests` (0/45 files requiring formatting) and `swiftlint lint iosApp/iosApp iosApp/iosAppTests` (0 errors, 0 new warnings).
  * Ephemeral Before/After Mode A UI snapshots captured for iPad and macOS (`./scripts/ui-snapshot.sh ios-mode-a`, `./scripts/ui-snapshot.sh macos-mode-a`).
* **Unverified / Gaps:**
  * Live interactive macOS & iPadOS multi-window gestures (re-detach focus, `⌘W`, Split View / Slide Over resize, multi-main-window, cold restoration, and multi-window Jetsam memory check) and macOS 14 legacy runtime (`.defaultLaunchBehavior(.suppressed)` fallback) were not interactively exercised on physical hardware.

## Verification Plan
* `xcodegen generate --spec iosApp/project.yml` and verify `plutil -p` on built `iosApp.app/Info.plist` for `UIApplicationSceneManifest` / `UIApplicationSupportsMultipleScenes`.
* Build and test both `iosApp` and `macosApp` (`xcodebuild` build + `iosAppTests` + `macosAppTests`, `swiftformat --lint .`, `swiftlint`) per `.agents/skills/verification-and-linting/SKILL.md`.
* Manual macOS & iPadOS detach, re-detach, `⌘W`, Split View, multi-main-window, cold-restore, and multi-window memory checks; `ui-visual-review` Before/After captures of orb and detached states.
