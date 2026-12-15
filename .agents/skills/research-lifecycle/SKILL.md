---
name: research-lifecycle
description: >-
  Manage exploratory architectural and design researches in specs/researches/:
  author or reconcile external drafts against the codebase, approve, decompose
  into parallel specs, and archive.
---

# Research Lifecycle

Use [`specs/README.md`](../../../specs/README.md) as the canonical contract for folder layout, status enums, and metadata headers.

## 1. Author (`Draft`)
1. Evaluate proposals, external references, or cross-cutting refactors against living code and [`wiki/`](../../../wiki/README.md) with **zero production code edits**.
2. Write `specs/researches/<slug>.md` with a top metadata block (`Status: Draft`, `Date`, `Source`, `Scope`, `Child Specs: Pending`) and an architectural trade-off evaluation.
3. Commit in a feature worktree if requested, then **stop and wait for user approval** before advancing or writing child specs.

## 2. Reconcile External Research (`Draft`)
1. Ensure externally authored research lives in `specs/researches/<slug>.md` with the standard metadata header (`Status: Draft`, `Date`, `Source`, `Scope`, `Child Specs: Pending`) and **zero production code edits**.
2. Audit every recommendation, library, and version assumption against [`gradle/libs.versions.toml`](../../../gradle/libs.versions.toml), [`iosApp/project.yml`](../../../iosApp/project.yml), [`AGENTS.md`](../../../AGENTS.md) invariants, and [`wiki/`](../../../wiki/README.md).
3. Classify findings: **Already Implemented** (do not re-spec), **Conflicting / Non-Applicable** (reject or adapt with rationale), and **Applicable with Adaptation** (ground to real modules/platform targets and note missing prerequisites).
4. Integrate or append a **Codebase Reconciliation & Architecture Review** section, keep `Status: Draft`, and **stop for user approval** before marking `Accepted`.

## 3. Approve (`Accepted`)
1. Only on explicit user approval, change status to `**Status:** Accepted`.
2. Commit, merge into `main`, and remove the temporary research worktree if one was used.

## 4. Decompose (`Decomposed`)
1. Re-read the `Accepted` research against current `main` to confirm assumptions still hold.
2. Break the work into wave-ordered, parallelizable specifications via [`spec-author`](../spec-author/SKILL.md), assigning explicit `Depends On` IDs and `Disjoint Ownership` file boundaries per wave.
3. Audit whether any generated spec requires `Wiki Impact` or `Skill Impact`, and include a wave-final doc/ADR sync spec (or explicit final-wave ownership of living docs/skills/README) during **Decompose**.
4. Add a `Child Specs` table/list linking every created `specs/NN_<slug>.md` file in the research header and update status to `**Status:** Decomposed`.
5. When the user approves a decomposed wave to land on `main`, use [`spec-approve`](../spec-approve/SKILL.md) to run the pre-merge ID check, update any shifted `Child Specs` and inter-spec `Depends On` links, commit, merge, and clean up the worktree.

## 5. Archive (`Completed` | `Superseded` | `Rejected`)
1. Run a read-only **Pre-Archive Independent Audit** over the combined multi-spec diff once all linked `Child Specs` reside in `specs/archive/`.
2. Transition to `Completed` (or `Superseded` / `Rejected`), update any still-active `Parent Research` header links if needed, and shift repository-relative links one level deeper (`../` -> `../../`) so links stay valid under `specs/researches/archive/`.
3. Move the file to `specs/researches/archive/<slug>.md` (immutable thereafter) and append a row under `## Research Archive Index` in [`specs/steps.md`](../../../specs/steps.md).
