---
name: issue-log-resolution
description: >-
  Manual on-demand evaluation and resolution of open issues in wiki/issue-log.md,
  routing fixes cleanly across wiki/, skills, AGENTS.md, or new specs.
---

# Manual Issue Log Evaluation & Resolution

**Manual-Only Execution**: Run this skill **only when explicitly requested by the user** (never automatically or in the background).

## 1. Triage & Root-Cause Verification

1. Read `[OPEN]` entries in [`wiki/issue-log.md`](../../../wiki/issue-log.md) and scan `Unverified / Gaps` in recently archived `specs/archive/` docs for recurring blind spots.
2. Verify each symptom against living source files, build scripts, or skills to pinpoint its root cause, grouping entries that share one cause.

## 2. Route Each Fix to the Right Layer

Before editing any rule, run a **Single Owner per Rule** check across `wiki/`, `.agents/skills/`, `README.md`, and `AGENTS.md` so guidance is consolidated rather than repeated:
- **Living System / Business Truth (`wiki/*.md`)**: Route business rules to `business-rules.md`, module/DI/build topology to `architecture-and-modules.md`, UI/component inventories to `design-systems-and-navigation.md`, performance to `performance-and-memory.md`, or decisions to `adr-index.md`.
- **Procedural Runbooks (`.agents/skills/*/SKILL.md`)**: Update only reusable commands, rules, or prohibitions. Keep skills lean and avoid bloat: use short imperative bullets, cite at most **1 canonical exemplar link per pattern** (plus direct edit/tool targets), keep component/screen inventories in `wiki/`, and never embed boilerplate blocks or per-spec changelogs.
- **Root Invariants (`AGENTS.md`)**: Only for non-negotiable repo-wide invariants, keeping total length strictly under **75 lines**.
- **Code Defects or Refactors (`specs/NN_*.md`)**: Never mix large code changes into doc-hygiene commits; draft an active spec per [`specs/README.md`](../../../specs/README.md) or ship small scoped fixes with full verification.

## 3. Close Queue Items

- Never leave triaged items dangling as `[OPEN]`.
- **`[RESOLVED]`**: Move verified fixes to `## Resolved Issues` in [`wiki/issue-log.md`](../../../wiki/issue-log.md) with the date and what changed.
- **`[DISMISSED]`**: Move intentional trade-offs or rejected proposals to `## Dismissed Issues` with explicit rationale so future sessions do not re-flag them.
- Never modify immutable specs under `specs/archive/`.
