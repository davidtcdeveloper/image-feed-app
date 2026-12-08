# 106 — Android Flexible Text Container Heights for Dynamic System Fonts

* **Status:** Implemented (Final)
* **Depends On:** None
* **Disjoint Ownership:** `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt`, `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchDiscoveryView.kt`

## Symptom & Root Cause
`Type.kt` uses `FontFamily.Default` across all Material 3 typography styles. With Android 18's standardized OEM default system font customization (and large user font scales), text rendered with wider or taller glyph metrics can wrap or exceed fixed container heights.

Two Compose text containers in Search currently hardcode fixed `.height(...)` modifiers instead of minimum-height constraints:
1. The Apply Filters `Button` in `SearchFiltersSheet.kt` (`Modifier.fillMaxWidth().height(48.dp)`).
2. `PopularTopicMatteTile` in `SearchDiscoveryView.kt` (`Modifier.fillMaxWidth().height(64.dp)` on `MatteSurface`, with `Modifier.fillMaxSize()` on its inner `Box`).

## Scoped Fix
1. In `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt`:
   * Replace `.height(48.dp)` on the Apply `Button` with `.heightIn(min = 48.dp)` (adding the `androidx.compose.foundation.layout.heightIn` import if absent).
2. In `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchDiscoveryView.kt`:
   * Replace `.height(64.dp)` on `MatteSurface` in `PopularTopicMatteTile` with `.heightIn(min = 64.dp)`.
   * Replace `.fillMaxSize()` on the inner `Box` with `.fillMaxWidth().heightIn(min = 64.dp)` (keeping `.padding(8.dp)` and `contentAlignment = Alignment.Center`) so the label stays vertically centered within the `64.dp` minimum height while allowing the tile to expand cleanly when system fonts or font scaling push text beyond `64.dp`.

## Target Files
* `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchFiltersSheet.kt`
* `androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchDiscoveryView.kt`

## Regression Test / Visual Check
* Verify Android compilation, unit tests, and Kotlin linters (`./gradlew :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest :androidApp:ktlintCheck :androidApp:detekt`).
* Run `ui-visual-review` Compose Preview captures for `SearchScreen` / `SearchDiscoveryView` and `SearchFiltersSheet` at default font scale (`1.0f`) and large font scale (e.g., `fontScale = 1.5f` or `2.0f`) to confirm identical baseline appearance at `1.0f` and zero clipping at larger scales.

## Wiki & Skill Impact
* **Wiki Impact:** None (no architectural or business-rule change).
* **Skill Impact:** None (no net-new reusable rule or command).

## Acceptance Criteria
- [x] Apply button in `SearchFiltersSheet.kt` uses `.heightIn(min = 48.dp)` instead of fixed `.height(48.dp)`.
- [x] `PopularTopicMatteTile` in `SearchDiscoveryView.kt` uses `.heightIn(min = 64.dp)` and keeps text vertically centered without clipping when text wraps under large font scales or taller system fonts.
- [x] Android build, unit tests, `ktlintCheck`, and `detekt` pass with zero warnings.
- [x] Compose Preview visual check confirms unchanged layout at default font scale and clean expansion without clipping at large font scale.

## Verification Record
* **Verified:**
  * `./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin :androidApp:ktlintCheck :androidApp:detekt` — `BUILD SUCCESSFUL` (0 errors, 0 ktlint/detekt issues).
  * Compose Preview renders via `./scripts/ui-snapshot.sh android-render`: `SearchFiltersSheetPreview` (`fontScale = 1.0f`), `SearchFiltersSheetLargeFontPreview` (`fontScale = 2.0f`), `PopularTopicTileWrappingLargeFontPreview` (`fontScale = 2.0f`), `SearchDiscoveryLargeFontPreview` (`fontScale = 2.0f`), and `SearchScreenPreview` (`fontScale = 1.0f`) — confirmed unchanged baseline at `1.0f` and clean expansion without clipping at `2.0f`.
* **Unverified / Gaps:**
  * `connectedDebugAndroidTest` on a live Android emulator/device was not executed (`ModalBottomSheet` window hosting and `SearchScreenInsetsTest` were verified via extracted `SearchFiltersSheetContent` previews and `:androidApp:compileDebugAndroidTestKotlin`).
