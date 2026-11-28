---
name: spec-author
description: >-
  Draft, size, number without collisions, and approve specifications in specs/
  prior to implementation.
---

# Specification Authoring

Follow [`specs/README.md`](../../../specs/README.md) for canonical status enums, required sections, and directory rules.

## 1. Select Spec Sizing Profile
- **External Research Guard**: When drafting from a `specs/researches/` document that is not yet `Accepted` or lacks codebase grounding, run [`research-lifecycle`](../research-lifecycle/SKILL.md)'s **Reconcile** step first before writing any spec.
- **Standard Spec** (features, architectural refactors, or research child specs): include Overview/Problem, Options Evaluated (when comparing alternatives), Architecture/Workstreams, `Parent Research` (if applicable), `Depends On`, `Disjoint Ownership` (for parallel waves), `Target Files`, `Wiki Impact`, `Skill Impact` (default `None` unless adding a net-new reusable rule or command), Acceptance Criteria (`- [ ]`), and Verification Plan.
- **Lite Bugfix Spec** (scoped defects): include Symptom & Root Cause, Scoped Fix, `Target Files`, Regression Test / Visual Check, `Wiki Impact` / `Skill Impact`, and Acceptance Criteria (`- [ ]`).

## 2. Allocate Collision-Safe Spec ID
1. Determine the highest numeric prefix across `specs/`, `specs/archive/`, `main`'s `specs/steps.md`, and active local branches' `specs/` directories, then use `max + 1`.
2. Never reuse an archived or in-flight `NN` ID.
3. If multiple specs are authored in one batch, assign consecutive `NN` IDs cleanly in dependency order.

## 3. Set Status & Respect the Human Gate
1. Default new specs to `**Status:** Draft`. Only set `**Status:** Approved` when the user explicitly requests approval.
2. When approving an existing `Draft` spec, verify `Depends On`, `Target Files`, and `Wiki Impact` are still accurate before setting `**Status:** Approved`.
3. **Stop before coding**: never start implementing a newly authored spec in the same turn unless the user explicitly instructed both authoring and implementation.

## 4. Pre-Merge ID & Reference Check
1. Before merging a spec-only branch (or batch) into `main`, inspect `git ls-tree --name-only main specs/ specs/archive/` and `main:specs/steps.md`.
2. If another branch claimed `NN` on `main` in the meantime, renumber the spec filename, `# Specification NN:` heading, any intra-wave `Depends On` or parent research `Child Specs` links, and the commit message before merging.
