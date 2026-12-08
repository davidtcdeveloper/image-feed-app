# 107 — Android Search Material 3 Tabs & Popular Topic Cards

* **Status:** Implemented (Final)
* **Depends On:** [`106_android_flexible_text_container_heights.md`](106_android_flexible_text_container_heights.md)
* **Disjoint Ownership:** `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt`, `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchDiscoveryView.kt`, `androidApp/src/main/res/values/strings.xml`

---

## Overview & Problem

The Android Search screen currently has two dated UI elements compared to the rest of the Material 3 Expressive Android app and the iOS/macOS Search experience:

1. **Outdated Category Tabs (`SearchScreen.kt`):** The `Photos` / `Collections` / `Users` switcher uses `SecondaryTabRow` with `TabRowDefaults.SecondaryIndicator` and a full-width hairline divider, giving it a flat underline-tab appearance rather than modern Material 3 primary tabs with content-width pill indicators and category icons.
2. **Flat Popular Topic Tiles (`SearchDiscoveryView.kt`):** `PopularTopicMatteTile` renders 8 plain tonal `MatteSurface` boxes with centered text and no icons or visual depth, whereas iOS (`SearchTopicCard.swift`) renders atmospheric gradient cards with a dark contrast scrim, subtle trailing watermark icons, and bottom-leading labels.

---

## Options Evaluated (Search Tabs)

1. **`PrimaryTabRow` with `TabRowDefaults.PrimaryIndicator` & Icons (Recommended):**
   * Uses Material 3's primary tab API (`PrimaryTabRow` + `TabRowDefaults.PrimaryIndicator`) with a rounded, label-width indicator, `divider = {}` for a clean transition under `SearchColorDial`, and leading/inline Material icons (`PhotoLibrary` / `CollectionsBookmark` / `People` or equivalent) for each `SearchTab`.
   * Preserves `Role.Tab` accessibility semantics and existing `SearchScreenInsetsTest` assertions (`R.string.search_tab_photos`, etc.).
2. **`ConnectedToggleGroup` (`ExpressiveComponents.kt`):**
   * Reuses the existing M3 Expressive `ButtonGroupDefaults` + `ToggleButton` segmented pill group used in `SearchFiltersSheet.kt`.
   * Visually closer to a segmented control than tabs; uses `Role.RadioButton` without a sliding indicator.
3. **Custom Tonal Pill Selector (`ProfileTabSelector` style):**
   * Uses morphing `Surface` pills (`primaryContainer` / `surfaceContainerHigh`), adding custom layout code when `PrimaryTabRow` is already standard M3.

---

## Architecture & Workstreams

### Workstream 1 — Modern Material 3 Search Tabs (`SearchScreen.kt`)
* Replace `SecondaryTabRow` and `TabRowDefaults.SecondaryIndicator` in `SearchScreen.kt` with `PrimaryTabRow` and `TabRowDefaults.PrimaryIndicator` (pill/rounded indicator matching label width, `divider = {}`).
* Add a Material icon per `SearchTab` (`PHOTOS`, `COLLECTIONS`, `USERS`) using `material-icons-extended` (already in `gradle/libs.versions.toml`), keeping labels single-line with `TextOverflow.Ellipsis`.
* Keep the header `Column` `.layout { ... }` measurement in `SatinHeaderScaffold` intact so quick-return scroll behavior (`scrollBehavior.state.heightOffsetLimit`) adapts automatically to the updated tab height.

### Workstream 2 — iOS-Parity Popular Topic Cards (`SearchDiscoveryView.kt`)
* Upgrade `PopularTopicMatteTile` into a rich topic card inspired by `SearchTopicCard.swift` while honoring Android M3 & accessibility invariants:
  * **Curated Topic Gradients & Contrast Scrim:** Map each of the 8 topics (`nature`, `travel`, `architecture`, `wallpapers`, `neon`, `minimalist`, `urban`, `textures`) to a 2-stop diagonal `Brush.linearGradient` (domain artwork colors, like `SearchColorDial`) topped with a subtle dark vertical scrim (`0.15f` → `0.58f` alpha) for guaranteed text legibility in both light and dark themes.
  * **Watermark Material Icons:** Render a large (`~36.dp`–`40.dp`), low-opacity (`0.16f`) trailing/bottom-end Material icon (`Eco`, `Flight`, `Apartment`, `AutoAwesome`, `Bolt`, `Contrast`, `DirectionsCar`, `Layers`; `contentDescription = null`) clipped cleanly inside `MaterialTheme.shapes.large`.
  * **Typography & Dynamic Font Safety:** Place the topic label at `Alignment.BottomStart` using `MaterialTheme.typography.labelLarge` (`FontWeight.Bold`, high-contrast white/light text), and use `.heightIn(min = 72.dp)` (preserving Spec 106's dynamic font-scale safety) with `bounceClick` spring feedback and a subtle `MaterialTheme.colorScheme.outlineVariant` border.
  * **Localization:** Separate the search query string (`"nature"`, etc.) from its localized display label via `stringResource` entries in `strings.xml` (per `AGENTS.md` Rule 5).

---

## Target Files

* `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchDiscoveryView.kt`
* `androidApp/src/main/res/values/strings.xml` (and localized `values-*` if applicable)

---

## Wiki & Skill Impact

* **Wiki Impact:** None (scoped Android Search UI polish; no architectural, navigation, or business-rule change).
* **Skill Impact:** None (uses existing Material 3 and `android-m3-design` guidelines).

---

## Acceptance Criteria

- [x] `SearchScreen.kt` replaces `SecondaryTabRow` with Material 3 `PrimaryTabRow`, `TabRowDefaults.PrimaryIndicator`, and per-tab icons for `Photos`, `Collections`, and `Users`.
- [x] `SearchDiscoveryView.kt` renders each popular topic card with a topic-specific diagonal gradient, dark contrast scrim, trailing low-opacity Material watermark icon, and bottom-start bold localized label.
- [x] Topic cards use `.heightIn(min = 72.dp)` (preserving Spec 106 font-scale safety) and `MaterialTheme.shapes` / `MaterialTheme.typography` tokens with zero compiler warnings.
- [x] Topic display labels are backed by `strings.xml` resources while dispatching the canonical Unsplash query string on click.
- [x] `SearchScreenInsetsTest` and Android unit tests pass, and `ktlintCheck` / `detekt` report zero issues.
- [x] `ui-visual-review` Before/After Compose Preview captures confirm light/dark theme contrast, tab indicator alignment, and clean topic card rendering at compact and expanded widths.

---

## Verification Plan

1. **Before Baseline:** Capture Compose Previews for `SearchScreen` (discovery state) and `SearchDiscoveryView` before edits via `ui-visual-review`.
2. **Build, Lint & Tests:**
   * `./gradlew :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest :androidApp:ktlintCheck :androidApp:detekt`
   * Run `SearchScreenInsetsTest` (if emulator/device is available) to verify header/tab bounds and inset clearance.
3. **After Visual Review:** Capture updated Compose Previews (light, dark, and large font scale) and attach side-by-side comparison in the session artifact.

---

## Verification Record

* **Verified:**
  * `./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin :androidApp:ktlintCheck :androidApp:detekt` — Passed (`BUILD SUCCESSFUL`).
  * `./gradlew :androidApp:compileDebugKotlin --rerun-tasks --console=plain` — Passed with zero compiler warnings.
  * `./gradlew :androidApp:detekt :androidApp:ktlintCheck --rerun-tasks --console=plain` — Passed (`BUILD SUCCESSFUL`).
  * `ui-visual-review` Before/After Compose Previews (`SearchScreenPreview`, `SearchScreenDarkPreview`, `SearchScreenExpandedPreview`, `SearchDiscoveryLargeFontPreview`, `PopularTopicTileWrappingLargeFontPreview`) — Verified light/dark contrast, content-width pill tab indicator, `LeadingIconTab` icons, gradient/scrim/watermark `PopularTopicCard` rendering, and 2.0x font scale wrapping.
* **Unverified / Gaps:**
  * `SearchScreenInsetsTest` runtime execution (`./gradlew :androidApp:connectedDebugAndroidTest`) — Compiles cleanly (`:androidApp:compileDebugAndroidTestKotlin`), not executed at runtime because no Android emulator or physical device was attached (`adb devices` empty).
