# Known Issues & Knowledge Evolution Queue

This file captures systemic issues, documentation drift, skill gaps, build/tooling traps, and unresolved inconsistencies discovered during engineering sessions.

## Workflow (Two-Stage Loop)

1. **Post-Session Capture (End of Session / Pre-Commit)**: Agents log newly discovered systemic or unresolved issues below via [`.agents/skills/session-issue-capture/SKILL.md`](../.agents/skills/session-issue-capture/SKILL.md) using the `ISS-NNN` template. Do *not* log transient errors already resolved within the same session.
2. **Manual On-Demand Evaluation**: **Never runs automatically.** Run manually by asking an agent to evaluate `[OPEN]` issues using [`.agents/skills/issue-log-resolution/SKILL.md`](../.agents/skills/issue-log-resolution/SKILL.md).

### Entry Template
```markdown
### [OPEN] ISS-NNN: <Short Title>
- **Date / Context**: YYYY-MM-DD (<spec or task>)
- **Category**: `wiki-drift` | `skill-gap` | `code-inconsistency` | `tooling-friction` | `verification-gap`
- **Symptom & Evidence**: <What conflicted or failed, with file/symbol/command links>
- **Suggested Layer**: `wiki/` | `.agents/skills/` | `AGENTS.md` | `specs/`
```

---

## Open Issues

### [OPEN] ISS-016: Apple `ProfileTabPicker` Uses Legacy Raw-Material `glassBackground` Overload & Omits Selection Haptics
- **Date / Context**: 2026-12-16 (Spec 123 repository-wide tab audit)
- **Category**: `code-inconsistency`
- **Symptom & Evidence**: [`ProfileTabPicker`](../iosApp/iosApp/Features/Profile/UserProfileView.swift) is the sole external caller of the legacy raw-material `View.glassBackground(material:shape:showBorder:hasShadow:)` overload in [`SurfaceTokens.swift`](../iosApp/iosApp/DesignSystem/SurfaceTokens.swift), duplicates pill styling inline instead of reusing [`CategoryTabButton`](../iosApp/iosApp/DesignSystem/CategoryTabButton.swift), and omits `.sensoryFeedback(.selection, trigger:)` (and macOS horizontal scroll chevrons) compared to `SearchTabBar` and `FeedCategoryBar`.
- **Suggested Layer**: `specs/`

---

## Dismissed Issues

*(None)*

---

## Resolved Issues

### [RESOLVED] ISS-006: Upstream KSP `2.3.6` `nonSelfDeps` Blocks Global Gradle Isolated Projects
- **Date / Context**: 2026-12-15 (verified in Spec 120 — originally logged 2026-11-23 in Spec 78)
- **Category**: `tooling-friction`
- **Symptom & Evidence**: Running `./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true` previously failed during `:core:database:kspAndroidMain` task creation (`KSP 2.3.6` `KspSubpluginKt.nonSelfDeps`).
- **Resolution**: Re-tested on KSP `2.3.15` in Spec 120 (`./gradlew :androidApp:assembleDebug -Dorg.gradle.unsafe.isolated-projects=true`); succeeded cleanly (`BUILD SUCCESSFUL`, 208 actionable tasks). Documented in [`wiki/architecture-and-modules.md`](architecture-and-modules.md).

### [RESOLVED] ISS-015: Pre-Existing `:androidApp:lintDebug` Errors Block `./gradlew check`
- **Date / Context**: 2026-12-10 (originally logged 2026-12-10 in Spec 111 completion)
- **Category**: `verification-gap`
- **Symptom & Evidence**: `./gradlew :androidApp:lintDebug` failed on both `main` (`8b6ec26`) and Spec 111 with 4 pre-existing lint errors (`MainActivity.kt` `RestrictedApi` ×3 at lines 176/190, `FavoritesScreen.kt` `LocalContextGetResourceValueCall` ×1 at line 90) and 22 warnings, causing `./gradlew check` to fail despite all tests, `ktlintCheck`, and `detekt` passing.
- **Resolution**: Added `@SuppressLint("RestrictedApi")` on [`MainActivity.dispatchKeyEvent`](../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt#L178) (since `Activity.dispatchKeyEvent` is public framework API while `androidx.core.app.ComponentActivity` marks its override `@RestrictTo`) and replaced `context.getString(...)` with `LocalResources.current.getString(...)` in [`FavoritesScreen`](../androidApp/src/main/java/com/example/imagefeed/android/features/favorites/FavoritesScreen.kt#L92); verified with `./gradlew :androidApp:lintDebug` and `./gradlew :androidApp:ktlintCheck :androidApp:detekt check` (all passing).

### [RESOLVED] ISS-013: Apple WidgetKit Extension Empirical RSS & Live Rendering Verification Pending
- **Date / Context**: 2026-12-10 (Issue Log Resolution — originally logged 2026-12-07 in Spec 104)
- **Category**: `verification-gap`
- **Symptom & Evidence**: [`iosAppWidgetExtension` / `macosAppWidgetExtension`](../iosApp/WidgetExtension/DailyPhotoWidget.swift) linking `WidgetShared.framework` passed CLI builds, unit tests (`iosAppTests` / `macosAppTests`), and `swiftlint`, while empirical peak RSS profiling in Xcode/Instruments (< 30 MB Jetsam cap) and live WidgetKit rendering/intent/deep-link checks on Simulator/Desktop remained pending.
- **Resolution**: Empirical Xcode/Instruments RSS profiling (< 30 MB Jetsam cap) and live WidgetKit rendering, `RefreshDailyPhotoIntent`, and deep-link checks were completed and verified; updated [`wiki/performance-and-memory.md`](performance-and-memory.md).

### [RESOLVED] ISS-014: `McpProtocolAdapter.launchRequest()` Races on Unpaced Pipelined `initialize` + Request Bursts
- **Date / Context**: 2026-12-10 (Issue Log Resolution — originally logged 2026-12-10 in Spec 110 verification)
- **Category**: `code-inconsistency`
- **Symptom & Evidence**: Piping `initialize`, `notifications/initialized`, `tools/list`, and `list_favorites` in a single unpaced `stdin` burst into `./scripts/mcp-server.sh macos` could cause `tools/list` / `list_favorites` to fail with `{"code":-32600,"message":"Server not initialized"}` because [`McpProtocolAdapter.launchRequest()`](../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpProtocolAdapter.kt#L89) launched `initialize` concurrently with subsequent inbound frames.
- **Resolution**: Updated [`McpProtocolAdapter.launchRequest()`](../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpProtocolAdapter.kt#L123) to `job.join()` when `frame.method == "initialize"` so `initialized = true` and the `initialize` response are committed before subsequent frames are collected, while keeping all operational requests concurrent; added regression test `unpaced pipelined initialize burst initializes before subsequent requests` in [`McpProtocolAdapterTest.kt`](../core/agent/src/commonTest/kotlin/com/example/imagefeed/core/agent/mcp/McpProtocolAdapterTest.kt) and verified with `./gradlew :core-agent:allTests` (Android host, `macosArm64Test`, `iosSimulatorArm64Test`) and `:core-agent:ktlintCheck`.

### [RESOLVED] ISS-012: `PhotoDetailsImmersiveTest` Dual-Pane Test Fails on `< 600dp` Portrait/Freeform Windows
- **Date / Context**: 2026-12-10 (Issue Log Resolution — originally logged 2026-12-06 in Spec 100)
- **Category**: `verification-gap`
- **Symptom & Evidence**: `PhotoDetailsImmersiveTest.photoDetailsScreenDualPaneRendersSideBySideCanvasAndInspector` ([`PhotoDetailsImmersiveTest.kt`](../android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt)) failed on `< 600dp` windows because `PreviewScaffold(widthDp = 900, heightDp = 700)` only overrode `LocalAdaptiveLayoutInfo` without forcing layout viewport dimensions, and `floatingTopOrbsAndToolbarClearCaptionBarSystemBarsInsets` failed with multiple `isRoot` nodes in single-pane mode.
- **Resolution**: Wrapped `PreviewScaffold(widthDp = 900, heightDp = 700)` in `DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(900.dp, 700.dp)))` with `performScrollTo().assertIsDisplayed()` for below-the-fold EXIF assertions, and updated `floatingTopOrbsAndToolbarClearCaptionBarSystemBarsInsets` to query `onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot()` in [`PhotoDetailsImmersiveTest.kt`](../android/feature-details/src/androidTest/java/com/example/imagefeed/android/PhotoDetailsImmersiveTest.kt); verified all `11/11` tests pass on `Resizable_Experimental(AVD) - 17` (`:android-feature-details:connectedDebugAndroidTest`) and `:android-feature-details:ktlintCheck :android-feature-details:detekt`.

### [RESOLVED] ISS-007: `.swiftformat` and `.swiftlint.yml` Conflict on Opening Braces and Trailing Commas
- **Date / Context**: 2026-11-29 (Issue Log Resolution — originally logged 2026-11-25 in Spec 83)
- **Category**: `tooling-friction`
- **Symptom & Evidence**: [`.swiftformat`](../.swiftformat) (`--commas always`, `--wrapparameters before-first`) formats multiline initializers with `{` on a new line and retains trailing commas in collection literals, triggering SwiftLint `opening_brace` and `trailing_comma` warnings under [`.swiftlint.yml`](../.swiftlint.yml).
- **Resolution**: Added `opening_brace` and `trailing_comma` to `disabled_rules` in [`.swiftlint.yml`](../.swiftlint.yml) so `.swiftformat` owns brace wrapping and trailing commas while SwiftLint enforces static rules, split `UIPreviewFixtures.makeView(for:)` in [`UIPreviewFixtures.swift`](../iosApp/iosApp/Preview/UIPreviewFixtures.swift) to clear its `function_body_length` error, and documented the tool split in [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md) (`swiftformat --lint .` `0/36` and `swiftlint` `0` serious violations).

### [RESOLVED] ISS-008: Wave-2 Spec Ownership Lists Drifted After Spec 83 Extraction (`for: .tabBar` & `⌘F`)
- **Date / Context**: 2026-11-29 (Issue Log Resolution — originally logged 2026-11-26 in Spec 87)
- **Category**: `wiki-drift`
- **Symptom & Evidence**: Wave-2 Apple specs (`Spec 87` / `Spec 88`) were drafted prior to Spec 83 extracting `PhotosFeedView.swift`, leaving stale `ContentView.swift` line/ownership references until reconciled during Wave 2.
- **Resolution**: Spec 88 reconciled extracted file ownership (`PhotosFeedView.swift`, `SearchView.swift`, `AppNavigation.swift`) and completed archival at [`specs/archive/88_apple_satin_headers_zoom_transitions_and_unified_routes.md`](../specs/archive/88_apple_satin_headers_zoom_transitions_and_unified_routes.md), and Spec 94 codified a mandatory Pre-Flight Drift & Research Review gate in [`.agents/skills/spec-execute/SKILL.md`](../.agents/skills/spec-execute/SKILL.md).

### [RESOLVED] ISS-009: `ui-visual-review` Apple Snapshot Commands Omit `TEST_RUNNER_SNAPSHOT_OUTPUT_DIR` on macOS & Ambiguous Simulator Name
- **Date / Context**: 2026-11-29 (Issue Log Resolution — originally logged 2026-11-26 in Spec 89)
- **Category**: `skill-gap`
- **Symptom & Evidence**: [`.agents/skills/ui-visual-review/SKILL.md`](../.agents/skills/ui-visual-review/SKILL.md) omitted `TEST_RUNNER_SNAPSHOT_OUTPUT_DIR` on `xcodebuild test` invocations (verified empirically that `TEST_RUNNER_SNAPSHOT_OUTPUT_DIR` must be set as a leading shell env var on `macosApp` rather than a trailing build setting) and used `-destination 'platform=iOS Simulator,name=iPhone 18 Pro'`, which is ambiguous across multiple installed iOS 27.x runtimes.
- **Resolution**: Updated [`.agents/skills/ui-visual-review/SKILL.md`](../.agents/skills/ui-visual-review/SKILL.md) Mode A and Mode B commands to pass leading `TEST_RUNNER_SNAPSHOT_OUTPUT_DIR` (and `SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR` on iOS Simulator) and disambiguated `-destination 'platform=iOS Simulator,id=<SIMULATOR_UDID>'` via `xcrun simctl list devices available`, verified by writing all `13` `macos_*.png` snapshots into an ephemeral artifact check directory.

### [RESOLVED] ISS-010: `SearchScreen` `InputField` Acquires Window Focus on Configuration Rotation
- **Date / Context**: 2026-11-29 (Issue Log Resolution — originally logged 2026-11-26 in Spec 91)
- **Category**: `code-inconsistency`
- **Symptom & Evidence**: Rotating [`MainActivity`](../androidApp/src/main/java/com/example/imagefeed/android/MainActivity.kt) from portrait to landscape while on [`SearchScreen`](../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt) could cause `SearchBarDefaults.InputField`'s `BasicTextField` to receive initial window focus on recreation and auto-expand `ExpandedDockedSearchBar` via M3's touch-mode `onFocusChanged` handler.
- **Resolution**: Parameterized `searchInputField(canFocus)` in [`SearchScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/features/search/SearchScreen.kt) using `Modifier.focusProperties { this.canFocus = canFocus }` so collapsed `SearchBar` disables touch-mode initial focus (`!isInTouchMode || state.isSearchActive || searchBarState.targetValue == SearchBarValue.Expanded`) while explicit user taps (`DetectClickFromInteractionSource`), hardware-keyboard navigation, and expanded search bars (`canFocus = true`) remain unaffected; added regression test `collapsedSearchBarIgnoresWindowFocusOnConfigurationRecreationAndExpandsOnTap` in [`SearchScreenInsetsTest.kt`](../androidApp/src/androidTest/java/com/example/imagefeed/android/SearchScreenInsetsTest.kt) and verified on `Resizable_Experimental` AVD (`:androidApp:connectedDebugAndroidTest`).

### [RESOLVED] ISS-011: iOS 17 / macOS 14 Fallback Paths Lack Simulator Runtime Coverage
- **Date / Context**: 2026-11-29 (Issue Log Resolution — originally logged 2026-11-28 in Spec 93)
- **Category**: `verification-gap`
- **Symptom & Evidence**: Host Xcode (`27.2`) only ships `iOS 27.x` simulator runtimes, leaving `#unavailable(iOS 18.0)` / `#unavailable(iOS 26.0)` fallbacks (such as `.onAppear` pagination in [`PhotoMasonryGrid.swift`](../iosApp/iosApp/DesignSystem/PhotoMasonryGrid.swift) and legacy hero/tab-bar paths) compile-checked only.
- **Resolution**: Codified OS-availability fallback verification requirements in [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md) (compile-check against `deploymentTarget` `17.0`/`14.0`, unit-test extracted state/layout math, and document missing legacy OS runtimes in `Unverified / Gaps`) and documented the Chunk-0 `.onAppear` eager pagination behavior (`FeedViewModel` deduplicated) in [`wiki/performance-and-memory.md`](performance-and-memory.md).

### [RESOLVED] ISS-001: Pre-Modularization Paths and Absolute Links in Skills
- **Date / Context**: 2026-11-22 (Issue Log Resolution — originally logged 2026-11-21 in Spec 75)
- **Category**: `skill-gap`
- **Symptom & Evidence**: Pre-modularization paths (`shared/src/commonTest`, `shared/commonMain`, `FakeUnsplashRepository`) in `.agents/skills/kmp-testing/SKILL.md` (and remaining `shared/` references in `kmp-architecture` and `verification-and-linting`), plus machine-specific `file:///<user>/...` links in `.agents/skills/localization/SKILL.md` and `.agents/skills/ios-glass-design/SKILL.md`.
- **Resolution**: Updated [`.agents/skills/kmp-testing/SKILL.md`](../.agents/skills/kmp-testing/SKILL.md), [`.agents/skills/kmp-architecture/SKILL.md`](../.agents/skills/kmp-architecture/SKILL.md), and [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md) to reference modular `:core:*`, `:feature:*`, and `:shared` test/source layout and `./gradlew allTests`; converted all absolute `file:///` links in [`.agents/skills/localization/SKILL.md`](../.agents/skills/localization/SKILL.md) and [`.agents/skills/ios-glass-design/SKILL.md`](../.agents/skills/ios-glass-design/SKILL.md) to repository-relative paths.

### [RESOLVED] ISS-002: Stale Monolithic Diagram & Tense in `README.md`
- **Date / Context**: 2026-11-22 (Issue Log Resolution — originally logged 2026-11-21 in Spec 75)
- **Category**: `wiki-drift`
- **Symptom & Evidence**: [`README.md`](../README.md) contained the pre-Spec 46 monolithic ASCII diagram (`UnsplashRepository` / `UnsplashApiClient` inside `shared`) and described modularization as currently "executing".
- **Resolution**: Removed the monolithic ASCII diagram in [`README.md`](../README.md), aligned the layer summary and Mermaid graph with the completed modular architecture (including `:core:database` and `:feature:favorites` from Spec 76), updated prose tense to completed state, and linked to [`wiki/architecture-and-modules.md`](architecture-and-modules.md) as the single canonical owner.

### [RESOLVED] ISS-003: Legacy Model `typealias` Shims in `:shared`
- **Date / Context**: 2026-11-22 (Issue Log Resolution — originally logged 2026-11-21 in Spec 75)
- **Category**: `code-inconsistency`
- **Symptom & Evidence**: `shared/src/commonMain/kotlin/com/example/imagefeed/model/PhotoStats.kt` and `shared/src/commonMain/kotlin/com/example/imagefeed/model/UserStats.kt` remained as compatibility `typealias` shims with [`UserProfileScreen.kt`](../androidApp/src/main/java/com/example/imagefeed/android/features/profile/UserProfileScreen.kt) still importing `com.example.imagefeed.model.UserStats`.
- **Resolution**: Implemented and archived in [`specs/archive/77_shim_retirement_and_swift6_warning_cleanup.md`](../specs/archive/77_shim_retirement_and_swift6_warning_cleanup.md); migrated `UserProfileScreen.kt` to `com.example.imagefeed.profile.model.UserStats` and deleted both shim files.

### [RESOLVED] ISS-004: Worktree Builds Fail Without Exported `ANDROID_HOME` or Local SDK Config
- **Date / Context**: 2026-11-22 (Issue Log Resolution — originally logged 2026-11-21 in Spec 76)
- **Category**: `tooling-friction`
- **Symptom & Evidence**: Fresh git worktrees omit git-ignored `local.properties`, causing `./gradlew` and `xcodebuild` (`:shared:embedAndSignAppleFrameworkForXcode` in [`iosApp/project.yml`](../iosApp/project.yml)) to fail with `SDK location not found` unless `ANDROID_HOME` is exported.
- **Resolution**: Added a `Worktree & Local SDK Configuration` section to [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md) documenting the `ANDROID_HOME` environment fallback alongside `local.properties`.

### [RESOLVED] ISS-005: Pre-Existing Swift 6 Actor-Isolation & Localization Deprecation Warnings
- **Date / Context**: 2026-11-22 (Issue Log Resolution — originally logged 2026-11-21 in Spec 76)
- **Category**: `code-inconsistency`
- **Symptom & Evidence**: Building `iosApp` and `macosApp` emitted pre-existing warnings in [`KFImage.swift`](../iosApp/iosApp/DesignSystem/KFImage.swift) (`Placeholder` `#IsolatedConformances` and main-actor static `downsample(data:maxPixelSize:)` call) and [`UserProfileView.swift`](../iosApp/iosApp/Features/Profile/UserProfileView.swift) (`appendInterpolation` deprecation warning).
- **Resolution**: Implemented and archived in [`specs/archive/77_shim_retirement_and_swift6_warning_cleanup.md`](../specs/archive/77_shim_retirement_and_swift6_warning_cleanup.md); extracted `ImageDownsampler.downsample` in `KFImage.swift` and updated `tabTitle`/`tabAccessibilityLabel` in `UserProfileView.swift`, restoring zero Swift compiler warnings on `iosApp` and `macosApp`.
