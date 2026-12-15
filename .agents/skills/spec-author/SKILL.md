---
name: spec-author
description: >-
  Draft, size, and collision-safely number specifications in specs/ prior to
  approval and implementation.
---

# Specification Authoring

Follow [`specs/README.md`](../../../specs/README.md) for canonical status enums, required sections, and directory rules.

## 1. Select Spec Sizing Profile
- **External Research Guard**: When drafting from a `specs/researches/` document that is not yet `Accepted` or lacks codebase grounding, run [`research-lifecycle`](../research-lifecycle/SKILL.md)'s **Reconcile** step first before writing any spec.
- **Standard Spec** (features, architectural refactors, or research child specs): include Overview/Problem, Options Evaluated (when comparing alternatives), Architecture/Workstreams, `Parent Research` (if applicable), `Depends On`, `Disjoint Ownership` (for parallel waves), `Target Files`, `Wiki Impact`, `Skill Impact` (default `None` unless adding a net-new reusable rule or command), Acceptance Criteria (`- [ ]`), and Verification Plan.
- **Lite Bugfix Spec** (scoped defects): include Symptom & Root Cause, Scoped Fix, `Target Files`, Regression Test / Visual Check, `Wiki Impact` / `Skill Impact`, and Acceptance Criteria (`- [ ]`).
- **Upgrade & Deletion Ripple-Sweep**: When raising OS/SDK minimums, bumping toolchain/plugin versions, or deleting shared types, include dead availability removal, non-code artifacts (`baseline-prof.txt`, `project.yml`, `scripts/*.sh`), and re-evaluating `## Dismissed Issues` in [`wiki/issue-log.md`](../../../wiki/issue-log.md).

## 2. Allocate Collision-Safe Spec ID
1. Determine the highest numeric prefix across `specs/`, `specs/archive/`, `main`'s `specs/steps.md`, and active local branches' `specs/` directories, then use `max + 1`.
2. Never reuse an archived or in-flight `NN` ID.
3. If multiple specs are authored in one batch, assign consecutive `NN` IDs cleanly in dependency order.

## 3. Set Draft Status & Hand Off
1. Default new specs to `**Status:** Draft`.
2. **Stop before coding**: never start implementing a newly authored spec in the same turn unless explicitly instructed.
3. When the user approves the spec(s) to land on `main`, hand off to [`spec-approve`](../spec-approve/SKILL.md) to run the pre-merge ID check, mark `Approved`, commit, merge into `main`, and clean up the worktree.
