# 130 — Sealed `UiState` Migration Finalization, ADR-16 & Research Archival

* **Status:** Approved
* **Parent Research:** [`uistate_sealed_class_migration.md`](researches/uistate_sealed_class_migration.md)
* **Wave:** 6 (Finalization — Zero Production Code)
* **Depends On:** `129` ([`129_android_compose_stability_configuration.md`](129_android_compose_stability_configuration.md))
* **Disjoint Ownership:** `wiki/architecture-and-modules.md`, `wiki/adr-index.md`, `wiki/issue-log.md`, `.agents/skills/kmp-architecture/SKILL.md`, `.agents/skills/kmp-testing/SKILL.md`, `specs/researches/uistate_sealed_class_migration.md`, `specs/researches/archive/uistate_sealed_class_migration.md`, `specs/steps.md`

## Overview / Problem
Once implementation Waves 0–5 (`124`–`129`) are archived in `specs/archive/`, the repository is code-complete (`8/8` Selective/Hybrid sealed `UiState`s, `0/15` nullables across states and `SearchFilters`, all 6 live ViewModel bugs resolved, and `config/compose/stability.conf` wired across all 3 Android Compose modules). However, transitional migration scaffolding—the temporary per-screen status table in [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md) and transitional qualifiers in [`.agents/skills/kmp-architecture/SKILL.md`](../.agents/skills/kmp-architecture/SKILL.md) and [`.agents/skills/kmp-testing/SKILL.md`](../.agents/skills/kmp-testing/SKILL.md)—must be removed, **ADR-16** must be permanently recorded in [`wiki/adr-index.md`](../wiki/adr-index.md), and the parent research [`uistate_sealed_class_migration.md`](researches/uistate_sealed_class_migration.md) must undergo its read-only Pre-Archive Independent Audit and archival into `specs/researches/archive/` per [`research-lifecycle`](../.agents/skills/research-lifecycle/SKILL.md) §5.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Dedicated Wave 6 Finalization & Archival Spec (zero production code edits)** | Runs the full cross-platform regression gate + Pre-Archive Independent Audit, removes all transitional docs/skill scaffolding, records ADR-16, and archives the parent research cleanly | **Selected** *(required by `research-lifecycle` §4.3 & §5)* |
| **B. Fold archival & ADR cleanup into Wave 5 (`129`)** | Mixes `build-logic` Compose compiler changes with multi-spec research archival and cross-platform Swift/Kotlin audits | Rejected *(muddies scope and prevents clean combined-diff audit)* |

## Architecture / Workstreams
1. **Steady-State Wiki & Skill Convergence (Zero Production Code Edits)**:
   * [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md): **Delete** the temporary `### UiState Sealed Migration Status (Transitive — 8/8 Complete)` table and all `"pending"` / `"flat vs. sealed"` mid-migration prose. Replace with a single concise permanent paragraph under `## 3. Shared MVI / UDF & Coroutine Lifecycle` stating the steady-state Selective / Hybrid sealed `UiState` architecture (`3` Pure Top-Level Sealed screens + `5` Hybrid Persistent Shell + Concrete Non-Generic Sealed Sub-State screens, `:core-mvi` `PaginationState` & `updateStateIf<T>`, non-nullable `SearchFilters` enums, granular Apple `@Observable` `setIfChanged` unpacking, zero redundant Android `initialValue`).
   * [`.agents/skills/kmp-architecture/SKILL.md`](../.agents/skills/kmp-architecture/SKILL.md) and [`.agents/skills/kmp-testing/SKILL.md`](../.agents/skills/kmp-testing/SKILL.md): strip all `"while transitional"` / `"migrated vs. flat"` qualifiers so both skills state permanent invariants cleanly while respecting `AGENTS.md` Skill Anti-Bloat Policy (`kmp-architecture` ≤ ~45 lines; `kmp-testing` ≤ ~36 lines).
   * Confirm [`AGENTS.md`](../AGENTS.md) remains untouched and strictly `< 75` lines.
2. **ADR Recording & Issue Log Sync**:
   * [`wiki/adr-index.md`](../wiki/adr-index.md):
     * Append **ADR-16**: *Adopt Selective/Hybrid Sealed `UiState` Modeling (Pure Top-Level Sealed for single-stream screens, Persistent Shell + Concrete Non-Generic `sealed interface` sub-states for multi-stream/multi-tab screens, shared `:core-mvi` `PaginationState` & `updateStateIf`, non-nullable `SearchFilters` enums, granular Apple `@Observable` unpacking, and `build-logic`-wired Android Compose `stabilityConfigurationFiles`)* — Status `Active`, referencing archived Specs `124`–`130`.
     * Annotate **ADR-04** (`Standardize presentation on Shared MVI / UDF...`) with `*(evolved with Selective/Hybrid sealed UiState modeling per ADR-16)*`.
   * [`wiki/issue-log.md`](../wiki/issue-log.md): close any resolved migration items and record any genuine systemic friction uncovered during Waves 0–5.
3. **Pre-Archive Independent Audit & Parent Research Archival (`research-lifecycle` §5)**:
   * Confirm all implementation child specs (`124`–`129`) reside in `specs/archive/`.
   * Run a read-only **Pre-Archive Independent Audit** over the combined multi-spec diff across Waves 0–5 verifying:
     * Zero remaining flat `UiState` subclasses, zero nullable fields across the 8 `UiState`s and `SearchFilters`, zero redundant Android `initialValue = XxxState()` calls, zero `!!` casts introduced, zero `model.**`/`presentation.**`/`kotlin.collections.List` entries in `config/compose/stability.conf`, and zero leaked Swift Export modules.
   * Update [`specs/researches/uistate_sealed_class_migration.md`](researches/uistate_sealed_class_migration.md) to `**Status:** Completed`, rewrite all three link categories before moving it to `specs/researches/archive/uistate_sealed_class_migration.md`:
     * Repo-relative links (`../../...` → `../../../...`).
     * `Child Specs` links (`../124_...`–`../130_...` → `../../archive/124_...`–`../../archive/130_...`).
     * Sibling archived research link (`archive/swift_export_migration_plan.md` → `swift_export_migration_plan.md`).
   * Append a row under `## Research Archive Index` in [`specs/steps.md`](steps.md).
4. **Full Cross-Platform Regression Gate**:
   * Execute the complete verification suite across Kotlin, `build-logic`, Android (`:androidApp`, `:android-core-ui`, `:android-feature-details`), Apple (`iosApp` and `macosApp` builds, lint, format, XCTest), Swift Export surface audit, and docs hygiene.

## Target Files
* [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md)
* [`wiki/adr-index.md`](../wiki/adr-index.md)
* [`wiki/issue-log.md`](../wiki/issue-log.md)
* [`.agents/skills/kmp-architecture/SKILL.md`](../.agents/skills/kmp-architecture/SKILL.md)
* [`.agents/skills/kmp-testing/SKILL.md`](../.agents/skills/kmp-testing/SKILL.md)
* [`specs/researches/uistate_sealed_class_migration.md`](researches/uistate_sealed_class_migration.md) *(moved to `specs/researches/archive/uistate_sealed_class_migration.md`)*
* [`specs/steps.md`](steps.md)

## Wiki Impact
Removes transitional migration scaffolding in [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md), records **ADR-16** and annotates **ADR-04** in [`wiki/adr-index.md`](../wiki/adr-index.md), and syncs [`wiki/issue-log.md`](../wiki/issue-log.md).

## Skill Impact
Strips transitional qualifiers from [`.agents/skills/kmp-architecture/SKILL.md`](../.agents/skills/kmp-architecture/SKILL.md) and [`.agents/skills/kmp-testing/SKILL.md`](../.agents/skills/kmp-testing/SKILL.md) (keeping both concise and within line targets).

## Acceptance Criteria
- [ ] Zero production Kotlin/Swift code edits are made in this spec; all child implementation specs (`124`–`129`) are verified archived in `specs/archive/`.
- [ ] Read-only Pre-Archive Independent Audit confirms `8/8` sealed `UiState`s, `0/15` nullables, zero redundant Android `initialValue` calls, safe `config/compose/stability.conf` scope, and clean Swift Export surface.
- [ ] `wiki/architecture-and-modules.md` has zero transitional migration tables or `"pending"`/`"flat vs. sealed"` prose and accurately documents the steady-state Selective/Hybrid architecture.
- [ ] `kmp-architecture/SKILL.md` (≤ ~45 lines) and `kmp-testing/SKILL.md` (≤ ~36 lines) state permanent invariants cleanly with zero transitional qualifiers, and `AGENTS.md` remains `< 75` lines.
- [ ] `wiki/adr-index.md` records **ADR-16** (referencing Specs `124`–`130`) and annotates **ADR-04**; `wiki/issue-log.md` is synced.
- [ ] Parent research is marked `Completed`, moved to `specs/researches/archive/uistate_sealed_class_migration.md` with shifted repo-relative links verified valid, and indexed under `## Research Archive Index` in `specs/steps.md`.
- [ ] Full cross-platform regression gate passes: `./scripts/verify.sh kotlin`, Android compile/unit/androidTest compilation across `:android-core-ui`, `:android-feature-details`, and `:androidApp`, `./scripts/verify.sh swift` (both `iosApp` and `macosApp`), `./scripts/verify.sh swift-export-audit`, and `./scripts/verify.sh docs`.

## Verification Plan
* **Kotlin, Android & `build-logic`**: `./scripts/verify.sh kotlin` and `./gradlew :android-core-ui:compileDebugAndroidTestKotlin :android-feature-details:compileDebugAndroidTestKotlin :androidApp:compileDebugAndroidTestKotlin`
* **Apple (`iosApp` + `macosApp`) & Swift Export Audit**: `./scripts/verify.sh swift` and `./scripts/verify.sh swift-export-audit`
* **Docs & Link Hygiene**: `./scripts/verify.sh docs` plus link validation over `specs/researches/archive/uistate_sealed_class_migration.md` and `wc -l AGENTS.md .agents/skills/kmp-architecture/SKILL.md .agents/skills/kmp-testing/SKILL.md`
