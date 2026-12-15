# Specifications Directory & Lifecycle

This directory is the **active specification work queue** for the Unsplash Image Feed project. When no features or refactorings are in flight, no numbered specs remain in this root folder.

> [!IMPORTANT]
> **Immutable Archive Policy:** All files inside [`specs/archive/`](archive) (including [`steps_01_to_74.md`](archive/steps_01_to_74.md)) are **final, immutable point-in-time historical records** and must **never** be modified. Current architecture, product/technical business rules, and design standards live exclusively in the **[Project Wiki](../wiki/README.md)**.

---

## Folder Structure

* `specs/NN_<slug>.md` — Active specifications (`Draft`, `Approved`, `In Progress`).
* [`specs/steps.md`](steps.md) — Compact changelog & archive index mapping every spec (`01`..`94+`) and archived research to its wiki area.
* `specs/researches/<slug>.md` — Active exploratory architectural/design evaluations (`Draft`, `Accepted`, `Decomposed`).
* [`specs/researches/archive/`](researches/archive) — Frozen historical researches (`Completed`, `Superseded`, `Rejected`).
* [`specs/archive/`](archive) — Frozen historical specifications (`Implemented (Final)`, `Superseded`, `Rejected`).

---

## Canonical Status Enums & Sizing

* **Research Statuses**: `Draft` → `Accepted` → `Decomposed` *(Child Specs linked)* → `Completed` *(archived)* | `Superseded` / `Rejected` *(archived)*.
* **Spec Statuses**: `Draft` → `Approved` → `In Progress` → `Implemented (Final)` *(archived)* | `Superseded` / `Rejected` *(archived)*.
* **Collision-Safe ID Allocation**: Pick `NN = max(specs/, specs/archive/, main:specs/steps.md, active local branches' specs/) + 1`; re-verify against `main` immediately before merge.
* **Spec Sizing**:
  * **Standard Spec**: Problem/Context, Options Evaluated (when comparing approaches), Architecture/Workstreams, `Parent Research` (if any), `Depends On`, `Disjoint Ownership` (for parallel waves), `Target Files`, `Wiki Impact`, `Skill Impact` (default `None`), `- [ ]` Acceptance Criteria, Verification Plan.
  * **Lite Bugfix Spec**: Symptom & Root Cause, Scoped Fix, `Target Files`, Regression Test / Visual Check, `Wiki/Skill Impact`, `- [ ]` Acceptance Criteria.

---

## Lifecycle Workflows

1. **Research ([`research-lifecycle`](../.agents/skills/research-lifecycle/SKILL.md))**: Author or reconcile external research drafts in `specs/researches/` as `Draft` against living code and `wiki/` with zero code edits, approve to `Accepted`, decompose into wave-ordered child specs (`Decomposed`), and archive to `specs/researches/archive/` when all child specs complete.
2. **Author ([`spec-author`](../.agents/skills/spec-author/SKILL.md))**: Draft in `specs/NN_<slug>.md` with a collision-safe `NN` ID as `Draft` and stop for review.
3. **Approve & Land ([`spec-approve`](../.agents/skills/spec-approve/SKILL.md))**: Validate draft spec(s), re-check `NN` against `main`, set `Approved`, commit, merge into `main`, and remove the authoring worktree.
4. **Execute ([`spec-execute`](../.agents/skills/spec-execute/SKILL.md))**: Pick the lowest-`NN` `Approved` spec whose `Depends On` are archived, isolate worktree `spec_<NN>_<slug>`, run a pre-flight drift check against `main`, capture *Before* UI baselines, implement strictly in scope, pass [`verification-and-linting`](../.agents/skills/verification-and-linting/SKILL.md) and [`ui-visual-review`](../.agents/skills/ui-visual-review/SKILL.md), and stop for approval.
5. **Complete & Archive ([`spec-complete`](../.agents/skills/spec-complete/SKILL.md))**:
   * Map every checked `- [x]` criterion to an executed command/test in `## Verification Record`, restrict `Unverified / Gaps` strictly to environment-blocked items (never unit-testable modified control flow—add a fake/stub unit test or `[OPEN] ISS-NNN`), and keep `Parent Research` links valid via [`specs/steps.md`](steps.md) or header updates on archival.
   * Update affected [`wiki/*.md`](../wiki/README.md) pages; edit [`.agents/skills/*/SKILL.md`](../.agents/skills) **only** for net-new reusable rules or commands—avoid bloat by keeping skills lean with short imperative bullets and no per-screen rollouts, inventories, or boilerplate blocks (keep `AGENTS.md` under 75 lines).
   * Log systemic issues in [`wiki/issue-log.md`](../wiki/issue-log.md) via [`session-issue-capture`](../.agents/skills/session-issue-capture/SKILL.md).
   * Re-check `NN` collision, set `Implemented (Final)`, move to `specs/archive/NN_<slug>.md`, append a 1-line row to [`specs/steps.md`](steps.md), archive any `Parent Research` whose child specs are all finalized, commit, merge into `main`, and delete standalone merged branches (`git branch -d`).
