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

### Android — Compose Preview Sidecar
- **Precondition**: Ensure `local.properties` sets `sdk.dir` in worktrees and check `~/.android/cli/sidecars/compose-preview.json` via `curl -s <URL>/api/status`. If the log shows an outdated CLI, run `android update` (unsandboxed) then `POST http://127.0.0.1:<PORT>/__launcher/retry`.
- **Render**: `POST <URL>/api/session` with header `X-Sidecar-Conversation: <conversation-id>`, `"project_dir"`, `"reference": "gradle://.?:<module>@debug"` (`androidApp`, `android-core-ui`, or `android-feature-details`), `"fqns"`, `"output_dir"`, and `"wait": true`. Never invoke `android preview render` directly.
- Target stateless `@Preview` functions (Compact Light/Dark, Expanded `900x700`) in `androidApp/.../*Screen.kt` (check existing `@Preview` blocks in the edited screen or `designsystem/`).

### Apple (`iosApp` & `macosApp`) — Two-Tier Matrix
Run `xcodegen generate --spec iosApp/project.yml` after any `project.yml` or source-list change. Pass `TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="<output-dir>"` (plus `SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR="<output-dir>"` on iOS Simulator) to route PNGs into the artifact directory, and resolve an unambiguous simulator `id=<UDID>` (or `OS=<version>`) via `xcrun simctl list devices available` when multiple runtimes exist.

| Mode | Target | Speed | When to Use |
| :--- | :--- | :--- | :--- |
| **Mode A: Fast Hosting *(Default)*** | [`UIVisualSnapshotTests.swift`](../../../iosApp/iosAppTests/UIVisualSnapshotTests.swift) (`UIHostingController` / `NSHostingView`) | ~2–5s | Typography, spacing, grids, cards/badges, color tokens, Light/Dark, Dynamic Type, empty/error states (~85% of specs). |
| **Mode B: Window-Server** | [`UIWindowServerSnapshotUITests.swift`](../../../iosApp/iosAppUITests/UIWindowServerSnapshotUITests.swift) + Xcode `RenderPreview` | ~15–25s | Live `.ultraThinMaterial` blurs, OS 26 `.scrollEdgeEffectStyle(.soft)` & `.floatGlass()`, floating bars, detented sheets, macOS `NavigationSplitView` chrome (~15% of specs). |

- Multi-column Apple grid changes must also capture iPad `.regular` (`3–5` column, `834×1194` portrait & `1194×834` landscape) Mode A snapshots and Mode B scrolled/topic-switch checks.

- **Mode A (unsandboxed)**:
  ```bash
  TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="<output-dir>" SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR="<output-dir>" xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=<SIMULATOR_UDID>' -only-testing:iosAppTests/UIVisualSnapshotTests CODE_SIGNING_ALLOWED=NO
  TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="<output-dir>" xcodebuild test -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' -only-testing:macosAppTests/UIVisualSnapshotTests CODE_SIGNING_ALLOWED=NO
  ```
- **Mode B (iOS Simulator only; use `Xcode MCP RenderPreview` on `#Preview` blocks for macOS live blurs to avoid TCC prompts)**:
  ```bash
  TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="<output-dir>" SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR="<output-dir>" xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=<SIMULATOR_UDID>' -only-testing:iosAppUITests/UIWindowServerSnapshotUITests CODE_SIGNING_ALLOWED=NO
  ```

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
