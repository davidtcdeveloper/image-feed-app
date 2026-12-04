---
name: ui-visual-review
description: >-
  Capture ephemeral Before and After UI snapshots across Android (Compose Preview Sidecar),
  iOS (Fast View Hosting or Window-Server XCUITest / RenderPreview), and macOS, and present
  visual comparisons in a session artifact before completing any UI specification.
---

# Cross-Platform UI Visual Review

Use this skill whenever a change touches UI layout, themes, typography, navigation chrome, or adaptive screens in `androidApp/` or `iosApp/iosApp/`.

## 1. Ephemeral Storage & Fixtures

- **Zero Git PNGs**: Never commit snapshot PNGs. Save captures exclusively under `<Artifact Directory Path>/ui-review/<spec-id>/before/<platform>/` and `.../after/<platform>/`.
- Keep previews/snapshots offline and Unsplash-compliant using color/BlurHash placeholders and static fixtures ([`CorePreviewFixtures.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/preview/CorePreviewFixtures.kt), [`DetailsPreviewFixtures.kt`](../../../android/feature-details/src/main/java/com/example/imagefeed/android/features/details/DetailsPreviewFixtures.kt), [`FeaturePreviewFixtures.kt`](../../../androidApp/src/main/java/com/example/imagefeed/android/preview/FeaturePreviewFixtures.kt), [`UIPreviewFixtures.swift`](../../../iosApp/iosApp/Preview/UIPreviewFixtures.swift))—never fetch or store real Unsplash images.

## 2. Platform Capture Tools

Use [`scripts/ui-snapshot.sh`](../../../scripts/ui-snapshot.sh) (unsandboxed) for all capture commands so invocations start with a stable prefix (`./scripts/ui-snapshot.sh ...`) for terminal auto-approval. Never prefix invocations with inline `VAR=...` assignments or shell substitutions.

### Android — Compose Preview Sidecar
- **Precondition**: Ensure `local.properties` sets `sdk.dir` in worktrees and run `./scripts/ui-snapshot.sh android-status`. If the log shows an outdated CLI, run `android update` (unsandboxed) then `./scripts/ui-snapshot.sh android-retry`.
- **Render**: `./scripts/ui-snapshot.sh android-render <conversation-id> <output-dir> <fqn1> [fqn2 ...]` (posts to `/api/session` with `gradle://.?:<module>@debug` for `androidApp`, `android-core-ui`, or `android-feature-details`, and `"wait": true`). Never invoke `android preview render` directly.
- Target stateless `@Preview` functions (Compact Light/Dark, Expanded `900x700`) in `androidApp/.../*Screen.kt` (check existing `@Preview` blocks in the edited screen or `designsystem/`).

### Apple (`iosApp` & `macosApp`) — Two-Tier Matrix
Run `./scripts/ui-snapshot.sh xcodegen` after any `iosApp/project.yml` or source-list change, and resolve an unambiguous simulator `<SIMULATOR_UDID>` via `./scripts/ui-snapshot.sh ios-simulators` when multiple runtimes exist. The wrapper sets `TEST_RUNNER_SNAPSHOT_OUTPUT_DIR` (and `SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR` on iOS) internally.

| Mode | Target | Speed | When to Use |
| :--- | :--- | :--- | :--- |
| **Mode A: Fast Hosting *(Default)*** | [`UIVisualSnapshotTests.swift`](../../../iosApp/iosAppTests/UIVisualSnapshotTests.swift) (`UIHostingController` / `NSHostingView`) | ~2–5s | Typography, spacing, grids, cards/badges, color tokens, Light/Dark, Dynamic Type, empty/error states (~85% of specs). |
| **Mode B: Window-Server** | [`UIWindowServerSnapshotUITests.swift`](../../../iosApp/iosAppUITests/UIWindowServerSnapshotUITests.swift) + Xcode `RenderPreview` | ~15–25s | Live `.ultraThinMaterial` blurs, OS 26 `.scrollEdgeEffectStyle(.soft)` & `.floatGlass()`, floating bars, detented sheets, macOS `NavigationSplitView` chrome (~15% of specs). |

- Multi-column Apple grid changes must also capture iPad `.regular` (`3–5` column, `834×1194` portrait & `1194×834` landscape) Mode A snapshots and Mode B scrolled/topic-switch checks.

- **Mode A (unsandboxed)**:
  ```bash
  ./scripts/ui-snapshot.sh ios-mode-a <output-dir> <SIMULATOR_UDID>
  ./scripts/ui-snapshot.sh macos-mode-a <output-dir>
  ```
- **Mode B (iOS Simulator only; use `Xcode MCP RenderPreview` on `#Preview` blocks for macOS live blurs to avoid TCC prompts)**:
  ```bash
  ./scripts/ui-snapshot.sh ios-mode-b <output-dir> <SIMULATOR_UDID>
  ```

### Wrapper Script Maintenance
- Update [`scripts/ui-snapshot.sh`](../../../scripts/ui-snapshot.sh) and this skill together whenever sidecar endpoints, Gradle references, test targets, or `xcodebuild` flags change. Keep all dynamic env vars, JSON assembly, and multi-flag logic inside the script so callers only pass positional arguments.

## 3. Mandatory Before / After Gate

1. Capture **Before** into `.../before/` prior to UI edits.
2. Implement UI changes, pass [`verification-and-linting`](../verification-and-linting/SKILL.md), and capture **After** into `.../after/`.
3. Inspect representative `before`/`after` PNGs with `read_file` to verify non-blank rendering, contrast, and alignment.
4. Present Before vs. After comparisons (Markdown table + ````carousel`) in a session artifact and get user approval **before** marking a UI spec final.

## 4. Progressive Screen Readiness

Only make a screen preview/snapshot-ready when the active spec modifies it (`readiness fix → capture before → UI change → capture after`), using `#if DEBUG` / inspection guards while preserving public screen signatures and wiring. Log deferred readiness gaps in [`wiki/issue-log.md`](../../../wiki/issue-log.md).

| Symptom | Fix Pattern |
| :--- | :--- |
| Requires live ViewModel | Extract stateless `*ScreenContent` (Android) or add `#if DEBUG` preview init + `initialViewModel = nil` (Apple exemplar: [`PhotoDetailsViewModel.swift`](../../../iosApp/iosApp/Features/Details/PhotoDetailsViewModel.swift)). |
| Blank/faded Frame 0 | Bypass entrance animations when `LocalInspectionMode.current` or `isUISnapshotMode \|\| accessibilityReduceMotion` is active. |
| Map/platform widget crash | Render a localized placeholder under `LocalInspectionMode.current`, or omit network/coordinate triggers in offline fixtures. |
| Missing images / flaky diffs | Rely on color/BlurHash placeholders; isolate clocks, randomness, and network behind fixtures or inspection flags. |
