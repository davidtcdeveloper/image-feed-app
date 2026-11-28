# Specification 94: Standard Spec & Research Lifecycle Skills

**Status:** Implemented (Final)

* **Target Files:**
  * [`.agents/skills/research-lifecycle/SKILL.md`](../../.agents/skills/research-lifecycle/SKILL.md)
  * [`.agents/skills/spec-author/SKILL.md`](../../.agents/skills/spec-author/SKILL.md)
  * [`.agents/skills/spec-execute/SKILL.md`](../../.agents/skills/spec-execute/SKILL.md)
  * [`.agents/skills/spec-complete/SKILL.md`](../../.agents/skills/spec-complete/SKILL.md)
  * [`.agents/skills/issue-log-resolution/SKILL.md`](../../.agents/skills/issue-log-resolution/SKILL.md)
  * [`specs/README.md`](../README.md)
  * [`specs/steps.md`](../steps.md)
  * [`specs/researches/archive/`](../researches/archive)
  * [`AGENTS.md`](../../AGENTS.md)
  * [`README.md`](../../README.md)
  * [`wiki/README.md`](../../wiki/README.md)

---

## 1. Overview & Problem Statement

Reviewing 25 engineering sessions from Nov 21–28, 2026 (Specs 75–92) surfaced six recurring lifecycle gaps:
1. **Parallel Spec ID Collisions**: Concurrent branches independently picked `Spec 90` (`90_ios_details_tab_bar_overlap_fix.md` and `90_apple_ipad_masonry_grid_layout_and_balancing_fix.md`).
2. **Status Vocabulary Drift**: Specs and researches mixed `Draft`, `Proposed`, `Accepted`, and `Approved`.
3. **Unmanaged Completed Researches**: All 5 files in `specs/researches/` were already implemented (Specs 19, 42–45, 46–49, 68–70, 81–89) yet remained unarchived with stale `Proposed`/`Accepted` or missing status headers.
4. **Multi-Wave Drift**: Wave-2 specs failed when Wave-1 refactored target files without a pre-flight drift check (`ISS-008`).
5. **Skipped Gates & Closure**: Execution sessions occasionally skipped worktree reporting, `ui-visual-review` Before/After captures, scope bounds, or spec archival.
6. **Prescriptive Byte Caps vs. Bloat Hygiene**: A hard `100 lines / 6 KB` cap created brittle friction while failing to guide *how* to keep skills concise.

---

## 2. Target Lifecycle State Machines & Skills

### 2.1 Canonical State Machines (Single Owner: [`specs/README.md`](../README.md))
* **Researches (`specs/researches/`)**: `Draft` → `Accepted` → `Decomposed` *(Child Specs linked)* → `Completed` *(immutable in `specs/researches/archive/`)* | `Superseded` / `Rejected` *(immutable in `specs/researches/archive/`)*.
* **Specs (`specs/NN_<slug>.md`)**: `Draft` → `Approved` → `In Progress` → `Implemented (Final)` *(immutable in `specs/archive/`)* | `Superseded` / `Rejected` *(immutable in `specs/archive/`)*.

### 2.2 Four Vendor-Neutral Lifecycle Skills
1. **`research-lifecycle`**: Author (`Draft`, zero code edits) or reconcile externally authored research drafts against the codebase (`gradle/libs.versions.toml`, `iosApp/project.yml`, `AGENTS.md`, `wiki/`), approve (`Accepted`), decompose into wave-ordered parallel `Draft` specs (`Decomposed` with `Child Specs` links), and archive (`Completed` / `Superseded` / `Rejected`).
2. **`spec-author`**: Guard against unreconciled/unapproved research, choose **Standard** vs. **Lite Bugfix** sizing, allocate collision-safe `NN` across `specs/`, `specs/archive/`, `main:specs/steps.md`, and active local branches, set `Draft` (or `Approved` if requested), and stop before coding.
3. **`spec-execute`**: Pick lowest-`NN` `Approved` spec with satisfied `Depends On`, set up isolated worktree `spec_<NN>_<slug>`, run a pre-flight drift check against `main` + `Parent Research`, capture *Before* UI snapshots, implement strictly within scope, pass verification & *After* visual review, and stop for approval.
4. **`spec-complete`**: Verify `- [x]` + `## Verification Record`, sync `wiki/`, guard skill updates against bloat, run `session-issue-capture`, re-check `NN` collision, archive spec (`Implemented (Final)`) and register in `specs/steps.md`, auto-close `Parent Research` when all `Child Specs` are archived, clean scratch files, commit, and support merge/worktree cleanup.

### 2.3 Anti-Bloat Policy Adjustment
* Replace the prescriptive `100 lines / 6 KB` cap in `AGENTS.md`, `specs/README.md`, and `issue-log-resolution/SKILL.md` with explicit recommendations to keep skills lean, scannable, and free of multi-line templates, inventories, or duplicated `wiki/` prose (while keeping `AGENTS.md` strictly under 75 lines).

---

## 3. Acceptance Criteria

- [x] Live Spec `90` collision resolved by renumbering active `90_apple_ipad_masonry_grid_layout_and_balancing_fix.md` to `93_apple_ipad_masonry_grid_layout_and_balancing_fix.md`.
- [x] All 5 completed research files are updated with `Status: Completed` and `Child Specs` links, relative links shifted, moved to `specs/researches/archive/`, and indexed in `specs/steps.md` (`README.md` link updated).
- [x] `.agents/skills/research-lifecycle/SKILL.md`, `spec-author/SKILL.md`, `spec-execute/SKILL.md`, and `spec-complete/SKILL.md` exist, are vendor-neutral, use repository-relative links, and avoid bloat.
- [x] `specs/README.md`, `AGENTS.md` (`< 75` lines), `wiki/README.md`, and `.agents/skills/issue-log-resolution/SKILL.md` reflect the unified lifecycle and recommendation-based anti-bloat guidance (zero `6 KB` / `100 lines` cap references).
- [x] Relative link check, portability grep, and duplicate Spec ID check pass with zero errors and zero `.kt`/`.swift`/`.kts` edits.

---

## 4. Verification Record

* **Verified**:
  * `wc -lc AGENTS.md .agents/skills/*/SKILL.md`: `AGENTS.md` = 59 lines (`< 75`); new skills = 37 (`research-lifecycle`), 25 (`spec-author`), 29 (`spec-execute`), 29 (`spec-complete`) lines.
  * Cap removal grep (`grep -rnE "6 KB|100 lines" AGENTS.md specs/README.md wiki/ .agents/skills/`): 0 matches.
  * Portability grep across `AGENTS.md`, `specs/README.md`, and `.agents/skills/`: 0 vendor lock-in or absolute user path matches (only pre-existing historical lines in `wiki/design-systems-and-navigation.md` and `wiki/issue-log.md`).
  * Duplicate Spec ID scan across `specs/` and `specs/archive/`: 0 active/recent collisions (only historical pre-Spec-75 `21_*` group in `specs/archive/`).
  * Python relative link check across all 12 core created/modified docs (`409` links) and all 23 header links in `specs/researches/archive/*.md`: 0 broken links (plus 0 broken links on archived Spec 94 and `specs/steps.md` post-move).
  * `git status --short`: confirmed only documentation, skill, spec, and research files changed (zero `.kt`, `.swift`, `.kts`, or Xcode project edits).
* **Unverified / Gaps**:
  * Gradle, `xcodebuild`, `ktlintCheck`, `detekt`, `swiftformat`, and `swiftlint` were not run because zero code, build, or Apple project files were modified.
  * Pre-existing body links inside the 5 historical `specs/researches/archive/*.md` docs referencing pre-modularization file paths (`shared/src/...`, `GlassTheme.swift`, `ContentView.swift`) were preserved unmodified per the immutable archive policy (only relative depth `../` → `../../` was shifted).
