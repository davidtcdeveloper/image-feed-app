# 122 — Project Harness Quality Gates, Automated Guardrails & Lifecycle Hardening

* **Status:** Implemented (Final)
* **Related Archived Research:** [`apple_mcp_server_support.md`](../researches/archive/apple_mcp_server_support.md), [`swift_export_migration_plan.md`](../researches/archive/swift_export_migration_plan.md) *(Follow-up harness hardening after Specs `108`–`121`)*
* **Wave:** 5
* **Depends On:** `121`
* **Disjoint Ownership:** `config/detekt/detekt.yml` *(new)*, `build-logic/convention/src/*/kotlin/com/example/imagefeed/buildlogic/{QualityConventionPlugin,ConventionPluginsTest}.kt`, `.swiftlint.yml`, `.swiftformat`, `iosApp/project.yml` *(Swift concurrency settings)*, SwiftLint warning cleanup across 10 Apple Swift files, `androidApp/src/test/java/com/example/imagefeed/android/RepositoryHarnessInvariantsTest.kt` *(new)*, `scripts/verify.sh` *(new)*, `specs/README.md`, `.agents/skills/*/SKILL.md`, `AGENTS.md` *(inline 0-line edit)*, `wiki/{architecture-and-modules,business-rules}.md`, `README.md`

## Overview / Problem
Retrospective auditing of why Specs `115`–`121` were needed immediately after Specs `108`–`114` uncovered systemic blind spots in our build tooling, static analysis, automated invariant checks, verification scripts, spec lifecycle rules, and living documentation:
1. **Silent Swift 5.0 compilation:** [`iosApp/iosApp.xcodeproj/project.pbxproj`](../../iosApp/iosApp.xcodeproj/project.pbxproj) (`L1049`, `L1257`) emits `SWIFT_VERSION = 5.0` with no `SWIFT_STRICT_CONCURRENCY` in [`iosApp/project.yml`](../../iosApp/project.yml), meaning specs claiming *"zero Swift 6 concurrency warnings"* (`110`, `113`, `114`) were only checked under Swift 5.0 mode.
2. **Detekt is a silent no-op on KMP and hides 393 Android findings:** [`QualityConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/QualityConventionPlugin.kt#L36-L44) sets `task.ignoreFailures = true`, supplies no `config/detekt/detekt.yml`, and relies on Detekt `1.23.8`'s default `src/main/kotlin` path. Consequently `./gradlew detekt` emits **0 reports across all 13 KMP modules** while silently ignoring **393 Android findings** (mostly Compose `FunctionNaming`/`MagicNumber`, masking `7 UnusedPrivateMember` and `1 SwallowedException`).
3. **Non-blocking SwiftLint (36 warnings across 10/57 files):** Omitting `--strict` allows `swiftlint` to exit `0` with warnings, and `.swiftlint.yml` lacks custom rules guarding against `AsyncSequence` / Swift Export regressions (`weak self continue`, scattered `ExportedKotlinPackages.*`, obsolete `#available(iOS 18.0)`).
4. **Missing automated repo invariant tests & unified verification script:** Repeatable invariants (`:core-model` `descriptionText` parity, structural `@Suppress` allowlists, stale baseline/startup profile symbols, scoped non-nullable APIs, `modules.json` Swift Export surface allowlists, live MCP smoke checks, and living-doc freshness checks) rely on manual diligence rather than `./gradlew check` and an auto-approvable `scripts/verify.sh`.
5. **Spec/research lifecycle & prose drift:** Overlapping concurrent researches (`108`–`110` vs `111`–`114`) missed sibling-entrypoint smoke/migration checks; version bumps and type deletions missed non-code ripple sweeps (`baseline-prof.txt`, `ISS-006` on KSP `2.3.15`); `Unverified / Gaps` accepted unit-testable modified paths; archived `Parent Research` links broke when researches moved to `specs/researches/archive/`; and prose counts/versions drifted (`settings.gradle.kts` has `17` subprojects, not `16`; `verification-and-linting/SKILL.md:52` still cites `17.0`/`14.0`; `README.md:166` omits `iosApp/WidgetExtension`).

## Options Evaluated
| Area | Option A | Option B | Verdict |
| :--- | :--- | :--- | :---: |
| **Enforcement Mechanism** | Mechanical gates in Gradle/Detekt/SwiftLint/JUnit/`modules.json` + lean 2–4 bullet domain skill guardrails | Prose-only checklists in `AGENTS.md` / skills | **Option A** *(zero prompt-token bloat)* |
| **Invariant Checks** | Typed JUnit tests in Gradle (`RepositoryHarnessInvariantsTest`), SwiftLint `custom_rules`, and `modules.json` manifest inspection, orchestrated by `scripts/verify.sh` | Brittle repo-wide bash/regex greps | **Option A** |
| **Doc Counts & Versions** | Link `settings.gradle.kts` and `gradle/libs.versions.toml` as single sources of truth (keeping versions only when tied to an active constraint like `ISS-006`) | Maintain manual subproject counts and patch versions in prose | **Option A** |

## Architecture / Workstreams
1. **Blocking Multiplatform Detekt (`config/detekt/detekt.yml`, `QualityConventionPlugin.kt`, `ConventionPluginsTest.kt`)**:
   * Create `config/detekt/detekt.yml` with Compose-aware exemptions (`FunctionNaming`, `LongParameterList`, `MagicNumber` ignoring `@Composable`/`@Preview`) and `MaxLineLength: active: false` (since `ktlint` owns line wrapping).
   * Update `QualityConventionPlugin.kt` to attach `config/detekt/detekt.yml`, configure `DetektExtension.source` across KMP source sets (`commonMain`, `androidMain`, `appleMain`, `iosMain`, `macosMain`), wire `detektMetadataCommonMain` into `check`, and set `ignoreFailures = false`.
   * Run `./gradlew detekt detektMetadataCommonMain` across all subprojects, resolve real findings (`UnusedPrivateMember`, `SwallowedException`, non-Compose issues), and use a tracked baseline only if legacy Android UI `LongMethod` refactors exceed scope.
   * Expand [`ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) to assert Detekt scans `commonMain` and fails the build on a seeded violation.
2. **Swift Concurrency Enforcement & Blocking SwiftLint (`iosApp/project.yml`, `.swiftformat`, `.swiftlint.yml`, 10 Swift files)**:
   * Add project-level `SWIFT_STRICT_CONCURRENCY: complete` in [`iosApp/project.yml`](../../iosApp/project.yml) and empirically validate `SWIFT_VERSION: "6.0"` against Kotlin `2.5.0` Swift Export's `KotlinBase` (adopt `"6.0"` if clean, or document the exact intermediate Swift-5-with-`complete` / `@preconcurrency` bridge if upstream `KotlinBase` blocks `"6.0"`).
   * Update [`.swiftformat`](../../.swiftformat#L22) from `--swiftversion 5.9` to `--swiftversion 6.0`.
   * Burn down the 36 existing SwiftLint warnings across the 10 affected files (`SearchView.swift`, `UserProfileView.swift`, `SurfaceTokens.swift`, `UIPreviewFixtures.swift`, `AdaptiveLayoutHelperTests.swift`, `PhotoInspectorView.swift`, `PhotosFeedView.swift`, `PhotoDetailsView.swift`, `CollectionDetailView.swift`, `UIVisualSnapshotTests.swift`) — auto-fixing `legacy_swiftui_aspect_ratio` (4) and `implicit_optional_initialization` (3), cleaning `multiple_closures_with_trailing_closure` (7), and tuning [`.swiftlint.yml`](../../.swiftlint.yml) (`identifier_name.excluded: [a, r, g, b, i, j, x, y]` plus test/fixture length exclusions) so `swiftlint lint --strict` exits `0`.
   * Add 3 targeted `custom_rules` in `.swiftlint.yml`:
     * `weak_self_continue`: `guard\s+let\s+self\b[^\n]*else\s*\{\s*continue\s*\}`
     * `scattered_kotlin_export_packages`: `ExportedKotlinPackages\.` (excluding `iosApp/iosApp/App/KotlinExportAliases.swift`)
     * `obsolete_ios18_availability`: `#(un)?available\([^)]*(iOS\s+18\.0|macOS\s+15\.0)`
3. **Gradle Repository Architecture Guard Tests (`RepositoryHarnessInvariantsTest.kt`)**:
   * Following [`UiPackageBoundaryTest.kt`](../../androidApp/src/test/java/com/example/imagefeed/android/UiPackageBoundaryTest.kt), add a fast JUnit test suite executed on `./gradlew check` enforcing:
     * **`:core-model` `descriptionText` parity:** Every `data class` in `core/model` declaring `val description: String?` also exposes `val descriptionText: String?`.
     * **Structural `@Suppress` allowlist:** Fails on `@Suppress("LargeClass"|"LongMethod"|"TooManyFunctions")` outside an explicit allowlist (e.g., `shared/.../di/Metro.kt`).
     * **Baseline/Startup profile hygiene:** Fails if `androidApp/**/baseline-prof.txt` or `startup-prof.txt` references deleted symbols (such as `CommonFlow`) or missing internal package classes.
     * **Scoped non-nullable API guard:** Fails on nullable parameter or return types on public/internal functions in `:core-agent` and `:shared-widget` (excluding explicit platform/interop boundaries).
4. **Auto-Approvable Verification Entrypoint (`scripts/verify.sh`)**:
   * Create `scripts/verify.sh` with internal `ANDROID_HOME` discovery (matching `scripts/ui-snapshot.sh`) and 5 positional subcommands:
     * `kotlin`: `allTests`, `ktlintCheck`, `detekt`, `detektMetadataCommonMain`, `:androidApp:lintDebug`, `:androidApp:assembleDebug`, `./gradlew -p build-logic :convention:test`.
     * `swift`: `xcodegen`, `swiftformat --lint`, `swiftlint lint --strict` across all 4 Apple directories (`iosApp/iosApp`, `iosApp/iosAppTests`, `iosApp/iosAppUITests`, `iosApp/WidgetExtension`), plus `iosApp` and `macosApp` builds and unit tests.
     * `swift-export-audit`: Parses generated `*/build/SwiftExport/*/modules.json` manifests against an explicit module allowlist (immediately catching transitive leaks like `OrgJetbrainsKotlinx*` or `IoKtor*`) and checks `Shared.swift` / `WidgetShared.swift` for disallowed internal symbols.
     * `mcp-smoke [macos|ios-sim]`: Pipes deterministic `initialize` + `notifications/initialized` + pipelined burst (`tools/list` + `list_favorites`) through `./scripts/mcp-server.sh` and asserts valid NDJSON stdout and exit `0`.
     * `docs`: Verifies `wc -l AGENTS.md < 75`, `bash -n scripts/*.sh`, relative markdown link resolution across `wiki/`, `.agents/skills/`, `README.md`, and active `specs/`, and stale-token checks **strictly scoped to living current-state docs** (excluding `wiki/issue-log.md`, superseded ADR notes in `wiki/adr-index.md`, and immutable `specs/archive/`).
5. **Spec & Research Lifecycle Process Hardening (`specs/README.md`, 5 lifecycle `SKILL.md` files)**:
   * [`research-lifecycle/SKILL.md`](../../.agents/skills/research-lifecycle/SKILL.md): Require a wave-final doc/ADR sync spec (or explicit final-wave ownership of all living docs/skills/README) during **Decompose**, and add a read-only **Pre-Archive Independent Audit** over the combined multi-spec diff before archiving to `specs/researches/archive/`.
   * [`spec-author/SKILL.md`](../../.agents/skills/spec-author/SKILL.md): Add an **Upgrade & Deletion Ripple-Sweep** checklist whenever raising OS/SDK minimums, bumping toolchain/plugin versions, or deleting shared types (dead availability removal, non-code artifacts like `baseline-prof.txt`/`project.yml`/`scripts/`, and checking `## Dismissed Issues` in [`wiki/issue-log.md`](../../wiki/issue-log.md) for version-triggered re-evaluations).
   * [`spec-execute/SKILL.md`](../../.agents/skills/spec-execute/SKILL.md): Expand Step 2 Pre-Flight Drift Review to audit commits landed since authoring for **sibling-research entrypoints** consuming modified shared layers; expand Step 3.5 Self-Review to verify error/cancellation/deallocation paths, non-nullable APIs, zero structural `@Suppress`, and cross-entrypoint smoke checks.
   * [`spec-complete/SKILL.md`](../../.agents/skills/spec-complete/SKILL.md) & [`specs/README.md`](../README.md): Require every checked `- [x]` acceptance criterion to map to an executed command/test in `## Verification Record`; restrict `Unverified / Gaps` strictly to environment-blocked items (never unit-testable modified control flow — require a fake/stub unit test or `[OPEN] ISS-NNN` before completion); prevent archived `Parent Research` link rot (either link via `specs/steps.md` or update only the `Parent Research` header link when archiving the research).
   * [`spec-approve/SKILL.md`](../../.agents/skills/spec-approve/SKILL.md) & [`spec-complete/SKILL.md`](../../.agents/skills/spec-complete/SKILL.md): Separate worktree removal from branch deletion so standalone merged spec/research branches are always deleted (`git branch -d <branch>`) while leaving active IDE-managed worktrees untouched.
6. **Lean Domain Skill Guardrails & `AGENTS.md` (Zero Bloat)**:
   * Keep [`AGENTS.md`](../../AGENTS.md) at `62/75` lines (optional inline 4-word addition to Invariant 3: *"avoid structural linter `@Suppress` workarounds"* — 0 added lines).
   * Add 2–4 concise, timeless imperative bullets (no spec changelogs, no symbol inventories, ≤1 canonical exemplar link) to each of:
     * [`kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md): Swift Export surface hygiene (`modules.json` inspection, `internal` helpers, `SwiftExportVisibility.HIDDEN`, `descriptionText`, centralized `KotlinExportAliases.swift`, `.sealedType()` even in tests) + coroutine backpressure/streaming safety (no `withTimeoutOrNull` over `Semaphore.acquire()`, `onUndeliveredElement` + bounded channels, `NonCancellable` teardown, `HttpTimeout` + scoped `close()`, streaming `bodyAsChannel()` caps).
     * [`ios-glass-design/SKILL.md`](../../.agents/skills/ios-glass-design/SKILL.md): Sync `viewModel.state.value` initial hydration in `init`, `guard let self else { break }` / `MviObservation.swift` on deallocation, and `didComplete` + `defer` on UI-lock callbacks.
     * [`kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md): Strict offline/filesystem isolation on `appleTest`/`iosAppTests`/`macosAppTests`, injected `CoroutineDispatcher` + `TimeSource.WithComparableMarks`, and concurrent stdout draining before awaiting child-process exit.
     * [`verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md): Route checks through `./scripts/verify.sh`, add the Cross-Entrypoint Smoke Matrix for `:shared`/`iOSApp.swift` changes, enforce `scripts/*.sh` hygiene (`bash -n`, `iOS`-only `simctl` runtime filter, `Debug`/`Release` mtime selection, thin XcodeGen wrappers), and fix stale `17.0`/`14.0` & `#unavailable(iOS 18/26)` references at line `52`.
7. **Living Wiki & README Single-Source-of-Truth Refinement (`wiki/architecture-and-modules.md`, `wiki/business-rules.md`, `README.md`)**:
   * Replace hardcoded subproject counts (`16` vs actual `17` in [`settings.gradle.kts`](../../settings.gradle.kts)) and volatile patch versions in prose with links to [`settings.gradle.kts`](../../settings.gradle.kts) and [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml) (keeping exact versions only where bound to an active constraint like `ISS-006`).
   * Ensure [`README.md`](../README.md) includes `iosApp/WidgetExtension` in its `swiftlint` command (`L166`) and documents `./scripts/verify.sh`.
   * Ensure [`wiki/business-rules.md`](../../wiki/business-rules.md) permanently records MCP pool isolation (`LOCAL_FAVORITES` independent of upstream Unsplash cooldown), MCP UTM/attribution compliance (collections, topics, binary image resources, zero `PhotoDownloadTracker` calls), and JSON-RPC protocol errors vs `CallToolResult(isError = true)`.

## Target Files
* `config/detekt/detekt.yml` *(new)*
* [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/QualityConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/QualityConventionPlugin.kt)
* [`build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt)
* [`.swiftlint.yml`](../../.swiftlint.yml)
* [`.swiftformat`](../../.swiftformat)
* [`iosApp/project.yml`](../../iosApp/project.yml)
* [`iosApp/iosApp/Features/Search/SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift), [`UserProfileView.swift`](../../iosApp/iosApp/Features/Profile/UserProfileView.swift), [`SurfaceTokens.swift`](../../iosApp/iosApp/DesignSystem/SurfaceTokens.swift), [`UIPreviewFixtures.swift`](../../iosApp/iosApp/Preview/UIPreviewFixtures.swift), [`AdaptiveLayoutHelperTests.swift`](../../iosApp/iosAppTests/AdaptiveLayoutHelperTests.swift), [`PhotoInspectorView.swift`](../../iosApp/iosApp/Features/Details/PhotoInspectorView.swift), [`PhotosFeedView.swift`](../../iosApp/iosApp/Features/Feed/PhotosFeedView.swift), [`PhotoDetailsView.swift`](../../iosApp/iosApp/Features/Details/PhotoDetailsView.swift), [`CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift), [`UIVisualSnapshotTests.swift`](../../iosApp/iosAppTests/UIVisualSnapshotTests.swift)
* `androidApp/src/test/java/com/example/imagefeed/android/RepositoryHarnessInvariantsTest.kt` *(new)*
* `scripts/verify.sh` *(new)*
* [`specs/README.md`](../README.md)
* [`AGENTS.md`](../../AGENTS.md)
* [`.agents/skills/research-lifecycle/SKILL.md`](../../.agents/skills/research-lifecycle/SKILL.md), [`spec-author/SKILL.md`](../../.agents/skills/spec-author/SKILL.md), [`spec-approve/SKILL.md`](../../.agents/skills/spec-approve/SKILL.md), [`spec-execute/SKILL.md`](../../.agents/skills/spec-execute/SKILL.md), [`spec-complete/SKILL.md`](../../.agents/skills/spec-complete/SKILL.md), [`kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md), [`ios-glass-design/SKILL.md`](../../.agents/skills/ios-glass-design/SKILL.md), [`kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md), [`verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md)
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md), [`wiki/business-rules.md`](../../wiki/business-rules.md), [`README.md`](../../README.md)

## Wiki Impact
Updates [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) (links `settings.gradle.kts` / `gradle/libs.versions.toml` instead of hardcoded counts/patch versions) and [`wiki/business-rules.md`](../../wiki/business-rules.md) (permanent MCP pool isolation, attribution, and error contracts).

## Skill Impact
Updates `research-lifecycle`, `spec-author`, `spec-approve`, `spec-execute`, `spec-complete`, `kmp-architecture`, `ios-glass-design`, `kmp-testing`, and `verification-and-linting` with concise, non-bloated imperative rules.

## Acceptance Criteria
- [x] `QualityConventionPlugin` scans all KMP source sets (`detekt` + `detektMetadataCommonMain` in `check`) with `config/detekt/detekt.yml` and `ignoreFailures = false`, verified by `ConventionPluginsTest`.
- [x] `iosApp/project.yml` enables `SWIFT_STRICT_CONCURRENCY: complete` (and `SWIFT_VERSION: "6.0"` if Swift Export `KotlinBase` permits, or documented intermediate mode), `.swiftformat` uses `--swiftversion 6.0`, and `swiftlint lint --strict` passes at `0` warnings across all 4 Apple directories with all 3 `custom_rules` active.
- [x] `RepositoryHarnessInvariantsTest` passes under `./gradlew check` covering `:core-model` `descriptionText` parity, structural `@Suppress` allowlists, baseline/startup profile hygiene, and scoped non-nullable APIs.
- [x] `./scripts/verify.sh` implements `kotlin`, `swift`, `swift-export-audit` (`modules.json`), `mcp-smoke`, and scoped `docs` checks and passes end-to-end.
- [x] `specs/README.md`, lifecycle skills, domain skills, `AGENTS.md` (< 75 lines), `wiki/*.md`, and `README.md` reflect all process & single-source-of-truth updates with zero broken links.

## Verification Record
- **Verified:**
  - `./scripts/verify.sh kotlin` — `BUILD SUCCESSFUL` (860 tasks: `allTests`, `ktlintCheck`, `detekt`, `detektMetadataCommonMain`, `:androidApp:lintDebug`, `:androidApp:assembleDebug`; plus 14 `build-logic` `:convention:ktlintCheck :convention:test` tasks including `ConventionPluginsTest` commonMain Detekt failure test).
  - `./gradlew :androidApp:testDebugUnitTest --tests com.example.imagefeed.android.RepositoryHarnessInvariantsTest` — `4/4` tests passed.
  - `./scripts/verify.sh swift` — `0/58` SwiftFormat lint, `0` SwiftLint violations (`--strict` across all 4 Apple directories with `weak_self_continue`, `scattered_kotlin_export_packages`, `obsolete_ios18_availability`), and `macosApp` + `iosApp` builds & tests (`SWIFT_VERSION: "6.0"`, `SWIFT_STRICT_CONCURRENCY: complete`) `** TEST SUCCEEDED **`.
  - `./scripts/verify.sh swift-export-audit` — `Swift Export surface audit passed.`
  - `./scripts/verify.sh mcp-smoke macos` — `MCP smoke check passed.`
  - `./scripts/verify.sh docs` — `Docs check passed (AGENTS.md=62 lines).`
- **Unverified / Gaps:**
  - None.

## Verification Plan
* **Convention & Kotlin Gates:** `./gradlew -p build-logic :convention:test :convention:ktlintCheck` and `./scripts/verify.sh kotlin`
* **Apple, Swift Export & MCP Gates:** `./scripts/verify.sh swift`, `./scripts/verify.sh swift-export-audit`, and `./scripts/verify.sh mcp-smoke macos`
* **Documentation & Script Gates:** `./scripts/verify.sh docs`
