# Agent Guidelines & Codebase Rules

## Purpose
Senior collaborator rules for this KMP image-feed app. Keep responses concise, consult [Project Wiki](wiki/README.md) for current system/business truth, and load skills on-demand.

## Knowledge Base & Skills
* [Project Wiki](wiki/README.md) — Architecture, business rules, design systems, ADRs, and [issue-log.md](wiki/issue-log.md).
* [Research Lifecycle](.agents/skills/research-lifecycle/SKILL.md) — Author, reconcile external drafts, approve, decompose, and archive researches.
* [Spec Authoring](.agents/skills/spec-author/SKILL.md) — Size, collision-safe number, and draft specs in `specs/`.
* [Spec Approval](.agents/skills/spec-approve/SKILL.md) — Approve draft specs, re-check IDs, commit, merge to `main`, and clean up worktree.
* [Spec Execution](.agents/skills/spec-execute/SKILL.md) — Worktree pickup, drift check, scoped build, and visual/test gates.
* [Spec Completion](.agents/skills/spec-complete/SKILL.md) — Finalize criteria, wiki sync, archival, and worktree cleanup.
* [Session Issue Capture](.agents/skills/session-issue-capture/SKILL.md) — Log systemic conflicts, doc drift, and tooling friction into `wiki/issue-log.md`.
* [Issue Log Resolution](.agents/skills/issue-log-resolution/SKILL.md) — Manual on-demand triage of `wiki/issue-log.md`.
* [KMP Architecture & Lifecycle](.agents/skills/kmp-architecture/SKILL.md) — Shared boundaries, MVI, Metro DI, and coroutine scopes.
* [Verification & Linting](.agents/skills/verification-and-linting/SKILL.md) — Build, test, lint, and formatting commands.
* [UI Visual Review](.agents/skills/ui-visual-review/SKILL.md) — Ephemeral Before/After UI captures and review gate.
* [KMP Testing Strategy](.agents/skills/kmp-testing/SKILL.md) — Shared MVI ViewModel tests and fake repositories.
* [Android Material 3 & Navigation 3](.agents/skills/android-m3-design/SKILL.md) — Compose M3 tokens, Navigation 3, predictive back, adaptive panes, Glance widgets.
* [Apple Glass Design & HIG](.agents/skills/ios-glass-design/SKILL.md) — SwiftUI DesignSystem tokens, materials, detents, sensory feedback.
* [Localization](.agents/skills/localization/SKILL.md) — String tables, `AppError` mapping, native formatters, RTL safety.

## Core Invariants

1. **KMP Architecture & Shared MVI / UDF**:
   * All business logic, models, networking, and presentation state live in shared Kotlin (`:core:*`, `:feature:*`, `:shared` umbrella; see [Architecture Wiki](wiki/architecture-and-modules.md)).
   * Platform modules (`androidApp`, `iosApp`, `macosApp`) stay thin Compose/SwiftUI shells. `macosApp` compiles the same `iosApp/iosApp` sources, so every Swift edit must also build for macOS.
   * DI is compile-time **Metro** (`dev.zacsweers.metro`) only; never use Koin or dynamic DI.
   * Presentation uses [`MviViewModel`](core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/MviViewModel.kt), [`UiState`](core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/UiState.kt), [`UiIntent`](core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/UiIntent.kt), and [`UiEffect`](core/mvi/src/commonMain/kotlin/com/example/imagefeed/presentation/mvi/UiEffect.kt) with `viewModelScope` (Compose `viewModel { ... }` on Android; `viewModel.clear()` in `deinit` on Apple).

2. **Platform Build Policy**:
   * Changes to `shared/`, `:core:*`, `:feature:*`, or platform logic must verify **BOTH** Android and iOS; Apple-specific changes (`iosApp/**`, Apple Kotlin source sets, framework config) must **also** build `macosApp`. Never assume Kotlin compilation implies Swift compilation.

3. **Quality & Hygiene Standards**:
   * **Zero Warnings & Dead Code**: Resolve compiler warnings, avoid structural linter `@Suppress` workarounds, and remove obsolete properties, parameters, and imports in the same change.
   * **Non-Nullable APIs**: Never use nullable parameters or return types on new functions/methods; model absence with sealed result/input types or default empty values (except third-party/platform interop boundaries).
   * **Living Code & Skill Anti-Bloat Policy**: Keep skills lean, scannable, and free of bloat—use concise imperative rules, prohibitions, and CLI commands only. Never embed multi-line code templates, spec changelogs, component/file inventories, or prose duplicated in `wiki/`. Cite at most 1 canonical exemplar link per pattern (plus direct edit/tool targets) and keep snippets to short (< 4-line) suppressions, commands, or formulas.
   * **Host Permissions & Cleanliness**: Builds/tests/linters require unsandboxed host execution; stage only requested files and clean scratch files in `.agents/` before committing.
   * **Auto-Approvable Wrapper Scripts (`scripts/`)**: Keep dynamic env vars (`VAR=...`), sidecar JSON parsing, and multi-flag host commands inside `scripts/*.sh` invoked with positional args so terminal "Always Allow" prefix matching works; update the script and its skill together when flags, targets, or endpoints change.

4. **Security & Unsplash API Compliance**:
   * Never commit secrets (`local.properties` + `BuildKonfig` only). Hotlink Unsplash URLs with `ixid` intact (no disk image caching), show photographer attribution, trigger download tracking on save, and scale CDN widths by display scale (`UIScreen.main.scale` / `NSScreen.backingScaleFactor`).

5. **Localization & Typed Errors**:
   * Zero hardcoded UI strings (use Android XML / Apple String Catalogs), map typed `AppError` per platform, and use native plural/compact formatters.

## Token-efficient agent work
- Search first, read only needed lines; never re-read unchanged files. Run narrowest tests first, full suite once at the end.
- Wait inside one command instead of sleep-and-check loops; delegate broad searches to fast subagents.
- Reuse existing codebase, stdlib, Apple, KotlinX, or Compose APIs before adding code; keep changes minimal without dropping validation or accessibility.
- Lead with the result, skip narrating plans/tool calls, and stop after two failed attempts at the same fix to report findings.

## Commit & Planning Conventions
```text
<short title>

<quick description>

Spec: specs/[archive/]<actual-spec-file>.md
Model: <model name>
```
* **Specs & Researches**: Follow [`specs/README.md`](specs/README.md) via `research-lifecycle`, `spec-author`, `spec-approve`, `spec-execute`, and `spec-complete` (archiving finalized records into `specs/archive/` / `specs/researches/archive/` and indexing in [`specs/steps.md`](specs/steps.md)).
