# 123 — Android Pill Tab Row Unification (Search & Profile) & Old-Tab Cleanup

* **Status:** Implemented (Final)
* **Depends On:** None *(supersedes Spec [`107`](107_android_search_material_tabs_and_topics.md)'s `PrimaryTabRow` choice for Android Search tabs)*
* **Target Modules:** `:android-core-ui`, `:androidApp`, `iosApp` / `macosApp` *(Apple edits are strictly old-tab dead-code & string-catalog cleanup)*

---

## Overview & Problem

Android uses two inconsistent tab selector patterns across its tabbed screens, causing visual fragmentation, label truncation on compact widths, and subtle layout/accessibility issues:

1. **Cross-Screen Tab Inconsistency (`SearchScreen` vs. `UserProfileScreen`):**
   * [`SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt) renders a fixed-width Material 3 `PrimaryTabRow` with `LeadingIconTab` (`Photos`, `Collections`, `Users`) and `TabRowDefaults.PrimaryIndicator` (from archived Spec [`107`](107_android_search_material_tabs_and_topics.md)).
   * [`UserProfileTabs.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileTabs.kt) renders an ad-hoc horizontally scrollable `LazyRow` of morphing tonal pill `Surface` chips (`primaryContainer` / `surfaceContainerHigh`, optional count `Badge`, `outlineVariant` border on unselected pills).
2. **`Collections` Truncation on Compact Viewports & Scaled Fonts:**
   * `PrimaryTabRow` splits available width into 3 equal fixed-width slots while `LeadingIconTab` reserves horizontal space for an icon plus padding, truncating `"Collections"` (and localized or large-font labels) with `TextOverflow.Ellipsis` on compact phones (`360–412dp`) and elevated font scales.
3. **Ad-Hoc Pill Implementation & Initial Extraction Gaps (`ProfileTabSelector` & `PillTabRow`):**
   * The existing inline `ProfileTabSelector` lacks `Modifier.selectableGroup()`, sets `semantics { selected = isSelected }` manually on `Surface(onClick = ...)`, omits `MaterialTheme.motionScheme` M3 Expressive springs, lacks desktop `PointerIcon.Hand` hover and selection haptics, flashes fake `"0"` badges for `null` counts on preview-seeded users, formats counts via unlocalized `Int.toString()`, and unconditionally calls `animateScrollToItem(index)` (pushing already-visible leading tabs off-screen).
   * Code review (`#6`) of the initial `PillTabRow` extraction further identified key polish requirements: layout-gated visibility checks before auto-scroll (so `selectedIndex > 0` on initial mount or search-collapse re-entry never scrolls visible leading tabs off-screen), centered/minimal scroll-to-reveal, locale-native compact badge formatting (`formatStatValue`), remembered `tabs` lists for Compose skipping, dead-zone-free `MaterialTheme.shapes` corner morphing, constant `FontWeight.SemiBold` (avoiding selection width jitter), smooth border color animation, TalkBack plural item-count semantics without double-announcement, and expanded width/spacing alignment.
4. **Cross-Platform & Repository-Wide Tab Audit (`#7`):**
   * Repository-wide audit confirmed **0** remaining legacy underline/Material tabs (`TabRow`, `PrimaryTabRow`, `SecondaryTabRow`, `ScrollableTabRow`, `LeadingIconTab`, `Tab`, `TabRowDefaults`, `PrimaryIndicator`, `SecondaryIndicator`, `tabIndicatorOffset`) outside `SearchScreen.kt` (once migrated) across Android (`androidApp/`, `android/core-ui/`, `android/feature-details/`), and **0** segmented (`Picker(.segmented)`) or underline tabs across Apple (`iosApp/iosApp/`).
   * Audit identified exact obsolete old-tab artifacts requiring ripple-sweep cleanup: **98** stale lines (`96` Material `TabRow`/`TabKt`/`TabIndicator`/`PrimaryNavigationTabTokens` lines + `2` legacy `SearchScreenKt` `TabIndicatorScope` lines) across all 3 tracked Android baseline/startup profile files, an orphaned `"Tab"` key in [`Localizable.xcstrings`](../../iosApp/iosApp/Localizable.xcstrings) (leftover from Spec [`74`](74_macos_search_tab_bar_visual_consistency.md)), an unused `reduceTransparency` `@Environment` property in [`UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift), missing `.selectableGroup()` on [`FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt)'s `Role.Tab` `TopicCapsuleCard` `LazyRow`, and a stale tab-row comment in [`UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt).

---

## Options Evaluated & Design Decisions

| Option | Summary | Verdict |
| :--- | :--- | :---: |
| **Option A — Shared `PillTabRow` in `:android-core-ui`** | Extract a generic, reusable `PillTabRow<T : Any>` (`PillTabItem<T>`, sealed `PillTabBadge`) in `:android-core-ui` and back both `SearchTabSelector` and `ProfileTabSelector` with it. | **Selected** |
| **Option B — `PrimaryScrollableTabRow` + `LeadingIconTab`** | Relieves fixed-width truncation on Search, but keeps underline-indicator tabs on Search vs. tonal pills on Profile and retains horizontal icon bloat. | Rejected |
| **Option C — `ConnectedToggleGroup` (`ButtonGroupDefaults`)** | Segmented toggle buttons (`Role.RadioButton`) meant for filter sheets (`SearchFiltersSheet`), not horizontally scrollable `Role.Tab` navigation with optional count badges. | Rejected |

### Key Design Decisions
* **Module Placement (`:android-core-ui` `components/`):** Lives alongside shared Android UI primitives (`PhotoCard`, `CollectionMosaicCard`, `StatItem`, `ErrorView`) per Spec [`97`](97_android_selective_ui_module_extraction.md), keeping feature modules decoupled from `:androidApp`.
* **Non-Nullable API, Sealed `PillTabBadge` & Recomposition Stability:**
  * Adheres to `AGENTS.md` Invariant 3 by modeling optional tab counts with `@Immutable sealed interface PillTabBadge` (`data object None`, `data class Count(val value: Int, val contentDescription: String = "")`) instead of nullable `Int?`.
  * `PillTabItem<T : Any>` uses non-nullable `id: T`, `label: String`, `badge: PillTabBadge = PillTabBadge.None`, and a collision-safe default `key: String = if (id is Enum<*>) id.name else id.toString()` (safe when enums override `toString()`).
  * Callers (`SearchTabSelector`, `ProfileTabSelector`) resolve `stringResource(...)` / `pluralStringResource(...)` strings first and wrap `listOf(...)` in `remember(...)` keyed on resolved labels (and profile counts) so `PillTabRow` skips on unrelated parent recompositions under Compose Strong Skipping.
* **Locale-Native Badge Formatting & Null Count Parity:**
  * `PillTabBadge.Count` formats counts using `:android-core-ui`'s existing [`formatStatValue`](../../android/core-ui/src/main/java/com/example/imagefeed/android/components/StatItem.kt) (`formatStatValue(badge.value.coerceAtLeast(0))`) for compact, locale-native formatting per `.agents/skills/localization/SKILL.md` §4 & `AGENTS.md` #5 (never raw `Int.toString()`), preventing large Unsplash counts (e.g., `4820` → `"4.8K"` in `en_US`) from bloating pill width.
  * `ProfileTabSelector` maps `null` user counts (`user.totalPhotos`, `user.totalLikes`, `user.totalCollections`) to `PillTabBadge.None` rather than coercing to `0`, eliminating fake `"0"` flashes on preview-seeded users and matching Apple's [`UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift).
* **Material 3 Expressive Motion, Shape Morphing, Typography & Smooth Border Transition:**
  * Because `MaterialTheme.shapes.extraLarge` is `28.dp` while a `1.0x`-scale pill is `~36.dp` tall (clamping corners at `height / 2 = 18.dp`), animating raw `Dp` from `28.dp → 16.dp` hits an 83% clamped dead-zone. Instead, interpolate a `Float` morph factor (`animateFloatAsState` driven by `MaterialTheme.motionScheme.fastSpatialSpec<Float>()`) between `CircleShape` (`50%` radius, auto-clamped to `height / 2` across all font scales) when unselected and `MaterialTheme.shapes.medium` (`12.dp`) when selected, avoiding hardcoded `dp` corner literals (`android-m3-design/SKILL.md` §1) and delivering crisp visible morph contrast.
  * Use constant `FontWeight.SemiBold` for tab labels across selected and unselected states (matching Apple's [`CategoryTabButton.swift`](../../iosApp/iosApp/DesignSystem/CategoryTabButton.swift)) so toggling selection causes zero horizontal glyph-width jitter.
  * Container, content, badge, and border colors (`primaryContainer`/`onPrimaryContainer` vs. `surfaceContainerHigh`/`onSurfaceVariant`; `primary`/`onPrimary` vs. `surfaceContainerHighest`/`onSurfaceVariant`; border `outlineVariant` ↔ `Color.Transparent`) animate smoothly via `MaterialTheme.motionScheme.fastEffectsSpec<Color>()` without snapping `BorderStroke` ↔ `null`.
  * Pills apply `Modifier.pointerHoverIcon(PointerIcon.Hand)` for desktop/Chromebook ergonomics and fire `HapticFeedbackType.TextHandleMove` only when explicitly switching to an unselected tab (`!isSelected`).
* **Accessibility Semantics & Double-Announcement-Free TalkBack Parity:**
  * `LazyRow` applies `Modifier.selectableGroup()`; each `PillTabChip` uses M3 `Surface(selected = isSelected, onClick = ...)` (preserving `>= 48.dp` minimum interactive touch target and keyboard focus) with `Modifier.semantics { role = Role.Tab }`.
  * To match Apple's `"Photos, 312 items"` VoiceOver readout without causing TalkBack to double-announce (`"Photos, 312 items, Photos, 312"`) or breaking `onNodeWithText("Photos")` test matchers, `PillTabBadge.Count` carries `contentDescription: String = ""` and applies `Modifier.clearAndSetSemantics { contentDescription = badge.contentDescription }` **only** on the `Badge` when non-empty. `Surface` then merges `Text(tab.label)` + the badge's semantic description cleanly. `ProfileTabSelector` supplies this via a new localized plural in `androidApp/src/main/res/values/plurals.xml` (matching `android/core-ui/src/main/res/values/plurals.xml`).
* **Layout-Gated Visibility & Centered/Minimal Scroll-to-Reveal:**
  * `LaunchedEffect(selectedIndex)` keys strictly on `selectedIndex` (so badge updates never snap scroll back to index `0`), guards `selectedIndex >= 0 && tabs.isNotEmpty()`, and awaits the first non-empty layout pass via `snapshotFlow { listState.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }` before inspecting visibility—eliminating the initial-composition scroll bug where `selectedIndex > 0` (e.g., `ProfileTab.LIKES` on mount or `SearchTab.COLLECTIONS` on search-collapse re-entry) pushed visible leading tabs off-screen.
  * When the selected item is off-screen or clipped outside `[0, viewportEndOffset - afterContentPadding]`, scrolling centers the tab or scrolls minimally (`animateScrollBy`) so preceding neighbor tabs remain accessible rather than slamming the target to offset `0`.
* **Layout Alignment & Quick-Return Compatibility:**
  * `SearchTabSelector` stays inside `SearchScreenContent`'s layout-phase quick-return `Column` (`scrollBehavior.state.heightOffsetLimit = -placeable.height.toFloat()`), with balanced vertical spacing between `SearchColorDial` and `SearchTabSelector` (accounting for `Surface`'s `48.dp` min interactive target) and clean Expanded-width alignment alongside `SEARCH_BAR_MAX_WIDTH`.
  * `ProfileTabSelector` exposes `modifier: Modifier = Modifier` for API symmetry with `SearchTabSelector`, and [`UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt) avoids double-indented/clipped horizontal edge padding around the profile pill strip.
* **Apple Parity Assessment:**
  * Both [`SearchTabBar`](../../iosApp/iosApp/Features/Search/SearchView.swift) (`CategoryTabButton` inside `44pt` `.floatGlass(shape: Capsule())` with `.macOSHorizontalScroll()` and `.sensoryFeedback(.selection, trigger:)`) and [`ProfileTabPicker`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift) (scrollable capsule pills with count badges, `ScrollViewReader` centered auto-scroll, and `.macOSHorizontalScroll()`) already use pill tabs across iOS and macOS with zero segmented/underline tabs remaining.
  * Out-of-scope Apple parity polish noted for potential future follow-up (not blocking this Android unification): aligning `ProfileTabPicker`'s rectangular `.glassBackground(material:)` container, inline styling, selection haptics, and macOS step chevrons with `SearchTabBar`/`FeedCategoryBar`.

---

## Architecture & Workstreams

### Workstream 1 — Shared `PillTabRow` Component (`:android-core-ui`)
* Implement [`PillTabRow.kt`](../../android/core-ui/src/main/java/com/example/imagefeed/android/components/PillTabRow.kt) exposing KDoc-documented public APIs (`PillTabBadge`, `PillTabItem<T : Any>`, `PillTabRow<T : Any>`) and standalone Compose `@Preview`s (Light, Dark, badged, narrow overflow, `fontScale = 1.5f`) for Android Studio / component inspection.
* Apply:
  * Layout-gated visibility checking (`snapshotFlow { listState.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }`) + centered/minimal scroll-to-reveal
  * `formatStatValue(badge.value.coerceAtLeast(0))` badge formatting + `Badge`-scoped `clearAndSetSemantics` when `badge.contentDescription.isNotEmpty()`
  * Float-interpolated corner morph (`CircleShape` ↔ `MaterialTheme.shapes.medium`) via `fastSpatialSpec<Float>()`, constant `FontWeight.SemiBold`, and smooth border color animation (`outlineVariant` ↔ `Color.Transparent`) via `fastEffectsSpec<Color>()`
  * `selectableGroup()` + `Role.Tab` + `Surface(selected = ...)`, `PointerIcon.Hand`, and conditional haptics on `!isSelected`.
* Expand [`CoreUiComponentsTest.kt`](../../android/core-ui/src/androidTest/java/com/example/imagefeed/android/CoreUiComponentsTest.kt) covering:
  * `formatStatValue`-formatted badge rendering (including compact large counts and negative clamping), `Badge` semantic `contentDescription` without breaking `onNodeWithText`, and selection updates
  * Empty `tabs` safety, unmatched `selectedTab`, and re-clicking an already-selected tab
  * Initial composition with `selectedIndex == 1` (visible — leading tab stays visible) and `selectedIndex == 3` (off-screen — scrolls to reveal)
  * Visibility-preserving selection + scrolling back to a leading off-screen tab (`offset < 0`) and revealing a partially-clipped trailing tab
  * Badge-count update preserving user horizontal scroll position
  * Enum-`name` default keys when `toString()` collides
  * Compact width + large `fontScale` verifying `"Collections"` does not truncate
  * `LayoutDirection.Rtl` layout/scroll, `>= 48.dp` interactive height, and `SemanticsProperties.SelectableGroup`.

### Workstream 2 — Unify Search & Profile Tab Selectors (`:androidApp`)
* Add `androidApp/src/main/res/values/plurals.xml` *(new)* defining the localized item-count plural resource for Profile tab badge TalkBack announcements (zero hardcoded strings).
* Refactor `ProfileTabSelector` in [`UserProfileTabs.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileTabs.kt):
  * Add `modifier: Modifier = Modifier` parameter for symmetry with `SearchTabSelector`.
  * Map `null` counts to `PillTabBadge.None`, populate `PillTabBadge.Count(count, pluralStringResource(...))`, and wrap `tabs` in `remember(...)` keyed on resolved labels, counts, and semantic strings.
  * Delegate to `PillTabRow` and delete the duplicated inline `LazyRow`/`Surface`/animation/badge implementation.
* Add `SearchTabSelector` in [`SearchHeader.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt) with remembered `PillTabItem` list and balanced vertical spacing under `SearchColorDial`.
* Replace `PrimaryTabRow`, `TabRowDefaults.PrimaryIndicator`, and `LeadingIconTab` in [`SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt) with `SearchTabSelector` (aligning Expanded-width layout with `SEARCH_BAR_MAX_WIDTH`), and add a compact large-font `@Preview` (e.g., `SearchScreenLargeFontPreview` at `widthDp = 360`, `fontScale = 1.5f`) so `./scripts/ui-snapshot.sh android-render` captures non-truncation of `"Collections"` directly from `androidApp@debug`.
* Adjust [`UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt) so `ProfileTabSelector` has clean edge alignment without double-indented clipping.
* Update & expand feature UI tests:
  * Keep Search tab tests in [`SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt): `Role.Tab` selectable semantics & active tab switching, and quick-return collapse + restore asserting tab `top` returns near `initialBounds.top` after `swipeDown`.
  * Extract Profile tab UI tests into a dedicated `androidApp/src/androidTest/java/com/example/imagefeed/android/UserProfileTabsTest.kt` *(new)* covering all 4 `ProfileTab`s, `formatStatValue` count badges, TalkBack plural semantics without double-announcement, and `null` counts mapping to `PillTabBadge.None`.

### Workstream 3 — Old-Tab Audit Cleanup & Deletion Ripple-Sweep
*(Per `spec-author` Upgrade & Deletion Ripple-Sweep guidance; grounded in repository audit `#7` and code review `#6`.)*

* **Confirmed Zero Remaining Legacy Tabs:** Audit verified 0 remaining Android `TabRow`/`PrimaryTabRow`/`SecondaryTabRow`/`ScrollableTabRow`/`LeadingIconTab`/`Tab` callers outside `SearchScreen.kt` (once migrated) and 0 Apple segmented/underline tabs (`FeedScreen.kt` `TopicCapsuleCard` and `SearchFiltersSheet.kt` `ConnectedToggleGroup` are intentionally distinct controls).
* **Baseline & Startup Profile Pruning + Regression Guard:**
  * Remove all **98** stale lines (`96` Material `TabRow`/`TabKt`/`TabIndicator`/`PrimaryNavigationTabTokens` lines at `L6161–6183`, `L6749–6816`, `L7637–7641` + `2` legacy `SearchScreenKt` `TabIndicatorScope` lines at `L21822`, `L21838`) from all 3 tracked files:
    * [`androidApp/src/main/baseline-prof.txt`](../../androidApp/src/main/baseline-prof.txt)
    * [`androidApp/src/release/generated/baselineProfiles/baseline-prof.txt`](../../androidApp/src/release/generated/baselineProfiles/baseline-prof.txt)
    * [`androidApp/src/release/generated/baselineProfiles/startup-prof.txt`](../../androidApp/src/release/generated/baselineProfiles/startup-prof.txt)
  * Add a regression guard in [`RepositoryHarnessInvariantsTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/RepositoryHarnessInvariantsTest.kt) banning all removed Material tab symbols (`Landroidx/compose/material3/TabRow`, `Landroidx/compose/material3/TabKt`, `Landroidx/compose/material3/TabPosition`, `Landroidx/compose/material3/TabIndicator`, `TabIndicatorScope`, `PrimaryNavigationTabTokens`) across the 3 baseline/startup profile files.
* **Dead Code, Resource & Accessibility Parity Cleanup:**
  * Remove unused `PrimaryTabRow`, `TabRowDefaults`, `LeadingIconTab`, `Icons.Filled.PhotoLibrary`, `Icons.Filled.CollectionsBookmark`, `Icons.Filled.People`, `Color`, and `Dp` imports from [`SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt) (keep `libs.material.icons.extended` — still actively used across Android modules).
  * Remove the orphaned `"Tab"` key (`L2681–2691`) from [`iosApp/iosApp/Localizable.xcstrings`](../../iosApp/iosApp/Localizable.xcstrings) (0 Swift callers; leftover from Spec [`74`](74_macos_search_tab_bar_visual_consistency.md)).
  * Remove the dead `@Environment(\.accessibilityReduceTransparency) private var reduceTransparency` (`L296`) from [`iosApp/iosApp/Features/Profile/UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift).
  * Add `.selectableGroup()` to the `TopicCapsuleCard` `LazyRow` in [`FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt) (`L223`) for tablist semantics parity with `PillTabRow`.
  * Clean up the stale `// Custom Navigation Tab Row` comment in [`UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt) (`L288`).
* **Living Docs & Issue Log Check:**
  * Update [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md) to document `PillTabRow` among shared `:android-core-ui` `components/` primitives.
  * Confirmed `## Dismissed Issues` in [`wiki/issue-log.md`](../../wiki/issue-log.md) is empty (`*(None)*`) and zero living docs/skills reference the retired `PrimaryTabRow`/`LeadingIconTab`/`Picker(.segmented)` patterns.

---

## Target Files

* [`android/core-ui/src/main/java/com/example/imagefeed/android/components/PillTabRow.kt`](../../android/core-ui/src/main/java/com/example/imagefeed/android/components/PillTabRow.kt) *(new)*
* [`android/core-ui/src/androidTest/java/com/example/imagefeed/android/CoreUiComponentsTest.kt`](../../android/core-ui/src/androidTest/java/com/example/imagefeed/android/CoreUiComponentsTest.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileTabs.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileTabs.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchHeader.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt)
* [`androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt`](../../androidApp/src/main/java/com/example/imagefeed/android/features/feed/FeedScreen.kt)
* [`androidApp/src/main/res/values/plurals.xml`](../../androidApp/src/main/res/values/plurals.xml) *(new)*
* [`androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt)
* [`androidApp/src/androidTest/java/com/example/imagefeed/android/UserProfileTabsTest.kt`](../../androidApp/src/androidTest/java/com/example/imagefeed/android/UserProfileTabsTest.kt) *(new)*
* [`androidApp/src/test/java/com/example/imagefeed/android/RepositoryHarnessInvariantsTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/RepositoryHarnessInvariantsTest.kt)
* [`androidApp/src/main/baseline-prof.txt`](../../androidApp/src/main/baseline-prof.txt)
* [`androidApp/src/release/generated/baselineProfiles/baseline-prof.txt`](../../androidApp/src/release/generated/baselineProfiles/baseline-prof.txt)
* [`androidApp/src/release/generated/baselineProfiles/startup-prof.txt`](../../androidApp/src/release/generated/baselineProfiles/startup-prof.txt)
* [`iosApp/iosApp/Localizable.xcstrings`](../../iosApp/iosApp/Localizable.xcstrings)
* [`iosApp/iosApp/Features/Profile/UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift)
* [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md)

---

## Wiki Impact

* Update [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md) Section 1 (`### Material 3 Design, Surface Hierarchy & Motion` → `Color Palettes & Feature Subpackages` bullet) to list `PillTabRow` among shared `:android-core-ui` `components/` primitives backing `SearchScreen` (`SearchTabSelector`) and `UserProfileScreen` (`ProfileTabSelector`).

## Skill Impact

* `None` — uses existing Material 3 Expressive motion, shape token, non-nullable API, localization, and accessibility rules already codified in `AGENTS.md`, `android-m3-design`, and `localization`.

---

## Acceptance Criteria

- [x] `:android-core-ui` provides a KDoc-documented, non-nullable, `@Immutable` `PillTabRow<T : Any>` (`PillTabItem<T>`, sealed `PillTabBadge` with `Count(value, contentDescription)`) with standalone Compose `@Preview`s (Light/Dark, badged, narrow overflow, `fontScale = 1.5f`), Float-interpolated `CircleShape` ↔ `MaterialTheme.shapes.medium` corner morphing via `fastSpatialSpec<Float>()` (zero clamped dead-zone or hardcoded corner `dp` literals), constant `FontWeight.SemiBold`, smooth border color animation (`outlineVariant` ↔ `Color.Transparent`) via `fastEffectsSpec<Color>()`, `formatStatValue(badge.value.coerceAtLeast(0))` badge formatting, `selectableGroup()` + `Role.Tab` + `Badge`-scoped `clearAndSetSemantics` for non-empty `contentDescription`, `PointerIcon.Hand`, conditional haptics, and layout-gated visibility checking (`snapshotFlow`) with centered/minimal off-screen scroll reveal.
- [x] `ProfileTabSelector` (`UserProfileTabs.kt`, with `modifier: Modifier = Modifier`, `null` counts mapped to `PillTabBadge.None`, and localized plural TalkBack descriptions from `androidApp/src/main/res/values/plurals.xml`) and `SearchTabSelector` (`SearchHeader.kt` / `SearchScreen.kt`, with a new compact large-font `@Preview` on `SearchScreen.kt`) both remember their `tabs` lists and delegate to `PillTabRow`, eliminating `"Collections"` truncation on compact widths and large font scales while maintaining clean spacing, Expanded-width alignment, Profile edge alignment, and Search quick-return collapse/restore.
- [x] Zero legacy underline/Material tabs (`TabRow`/`PrimaryTabRow`/`SecondaryTabRow`/`ScrollableTabRow`/`LeadingIconTab`/`Tab`) remain in Android and zero segmented/underline tabs remain in Apple; `FeedScreen.kt`'s `TopicCapsuleCard` `LazyRow` adds `.selectableGroup()` and `UserProfileScreen.kt` removes the stale tab-row comment.
- [x] All 98 stale lines (`96` Material tab lines + `2` legacy `SearchScreenKt` `TabIndicatorScope` lines) are removed from all 3 tracked Android baseline/startup profile files (`baseline-prof.txt` / `startup-prof.txt`), guarded by `RepositoryHarnessInvariantsTest.kt` banning `Landroidx/compose/material3/TabRow`, `Landroidx/compose/material3/TabKt`, `Landroidx/compose/material3/TabPosition`, `Landroidx/compose/material3/TabIndicator`, `TabIndicatorScope`, and `PrimaryNavigationTabTokens`; orphaned `"Tab"` key in `iosApp/iosApp/Localizable.xcstrings` and unused `reduceTransparency` in `UserProfileView.swift` are removed; `wiki/design-systems-and-navigation.md` documents `PillTabRow`.
- [x] `CoreUiComponentsTest`, `SearchScreenInsetsTest` (including restored-`top` quick-return assertion), and `UserProfileTabsTest` cover all pill-tab, `formatStatValue`, TalkBack badge semantics, scroll, RTL, font-scale, touch-target, and null-badge edge cases and pass on an Android emulator/device.
- [x] `./scripts/verify.sh kotlin`, `./scripts/verify.sh swift` (verifying both `iosApp` and `macosApp` builds/tests/lint for the Apple cleanup edits), and `./scripts/verify.sh docs` all pass with zero warnings or errors.
- [x] `ui-visual-review` Before/After Compose Previews rendered via `./scripts/ui-snapshot.sh android-render` (`gradle://.?:androidApp@debug`) verify light/dark contrast, pill corner-morph aesthetics, zero `"Collections"` truncation at compact width and large font scale (`SearchScreenLargeFontPreview`), and visual parity between `SearchScreen` and `UserProfileScreen` tabs.

---

## Verification Plan

1. **Kotlin Build, Static Analysis, Unit & Harness Invariant Tests:**
   * `./scripts/verify.sh kotlin` (includes `RepositoryHarnessInvariantsTest`, `ktlintCheck`, `detekt`, `detektMetadataCommonMain`, `:androidApp:lintDebug`, `:androidApp:assembleDebug`)
2. **Android Instrumented UI Tests (`CoreUiComponentsTest`, `SearchScreenInsetsTest`, `UserProfileTabsTest`):**
   * `./gradlew :android-core-ui:connectedDebugAndroidTest :androidApp:connectedDebugAndroidTest`
3. **Apple Multi-Target Gate (required for `Localizable.xcstrings` & `UserProfileView.swift` cleanup):**
   * `./scripts/verify.sh swift` (builds & tests both `iosApp` and `macosApp`, plus `swiftformat --lint` and `swiftlint lint --strict`)
4. **Documentation & Link Hygiene:**
   * `./scripts/verify.sh docs`
5. **Visual Review (`ui-visual-review`):**
   * Render `:androidApp` screen previews via `./scripts/ui-snapshot.sh android-render` (targeting `gradle://.?:androidApp@debug`, keeping `scripts/ui-snapshot.sh` unmodified) for `SearchScreen` (light, dark, compact, expanded, and new compact large-font preview) and `UserProfileScreen` (light, dark), and inspect side-by-side in the session artifact (`PillTabRow.kt` `@Preview`s provide standalone `:android-core-ui` IDE preview coverage).

---

## Verification Record

### Verified
* `./scripts/verify.sh kotlin` — passed (`allTests`, `testDebugUnitTest`, `RepositoryHarnessInvariantsTest`, `ktlintCheck`, `detekt`, `detektMetadataCommonMain`, `:androidApp:lintDebug`, `:androidApp:assembleDebug`, `:convention:ktlintCheck`, `:convention:test`; 0 warnings/errors).
* `./gradlew :android-core-ui:connectedDebugAndroidTest :androidApp:connectedDebugAndroidTest` — passed on `Resizable_Experimental(AVD) - 17` (`CoreUiComponentsTest`, `SearchScreenInsetsTest`, `UserProfileTabsTest`, and existing suites; 100% green).
* `./scripts/verify.sh swift` — passed (`XcodeGen`, `SwiftFormat` 0/58, `SwiftLint` 0 violations, `macosApp` build/tests, `iosApp` + `iosAppUITests`).
* `./scripts/verify.sh docs` — passed (`AGENTS.md=62 lines`, zero broken markdown links).
* `./scripts/ui-snapshot.sh android-render` — rendered and visually verified 7 Compose previews (`SearchScreenPreview`, `SearchScreenDarkPreview`, `SearchScreenExpandedPreview`, `SearchScreenLargeFontPreview`, `UserProfileScreenPreview`, `UserProfileScreenDarkPreview`, `UserProfileScreenExpandedPreview`) confirming light/dark contrast, corner-morph aesthetics, compact badges, edge-to-edge scrolling, and zero `"Collections"` truncation at `1.5x` font scale.

### Unverified / Gaps
* Live spoken TalkBack audio readout and dynamic Material You wallpaper theming on a physical Android device (automated Compose UI tests verify `Role.Tab`, `SelectableGroup`, and `Badge`-scoped `contentDescription` semantics; previews verify light/dark/large-font rendering).
