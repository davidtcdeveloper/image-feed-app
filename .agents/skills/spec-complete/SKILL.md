---
name: spec-complete
description: >-
  Finalize an implemented spec: verify criteria, sync wiki cleanly, capture
  issues, archive spec and completed parent research, commit, merge into main,
  and clean up the worktree.
---

# Specification Completion & Archival

Execute every step in order before declaring a specification complete.

## 1. Verify Acceptance & Verification Record
1. Confirm every checked `- [x]` acceptance criterion maps to an executed command/test in `## Verification Record`.
2. Populate `## Verification Record` with **Verified** (exact commands and observed results) and **Unverified / Gaps** (strictly environment-blocked items—never unit-testable modified control flow; add a fake/stub unit test or `[OPEN] ISS-NNN` first).

## 2. Sync Living Wiki & Guard Skills Against Bloat
1. Update affected [`wiki/*.md`](../../../wiki/README.md) pages (and [`wiki/adr-index.md`](../../../wiki/adr-index.md) for architectural decisions) with lasting truth.
2. Update `.agents/skills/*/SKILL.md` **only** for net-new reusable rules, prohibitions, or CLI commands—never append per-screen rollouts, file inventories, or bugfix changelogs. Keep [`AGENTS.md`](../../../AGENTS.md) under 75 lines and skills lean and free of boilerplate.
3. Run [`session-issue-capture`](../session-issue-capture/SKILL.md) if systemic friction, doc drift, or unresolved verification gaps remain.

## 3. Archive Spec & Auto-Close Parent Research
1. Before archiving and immediately before merging into `main`, inspect `git ls-tree --name-only main specs/ specs/archive/` and `main:specs/steps.md` to confirm no other branch claimed `NN`. If a collision occurred, renumber the spec file, heading, commit trailer, and `specs/steps.md` row (preserving index order) before archiving/merging.
2. Set `**Status:** Implemented (Final)`, shift `../` links if needed, move the file to `specs/archive/NN_<slug>.md`, and append a 1-line row to [`specs/steps.md`](../../../specs/steps.md).
3. If linked to an active `specs/researches/` document and **all** of its `Child Specs` now reside in `specs/archive/`, follow [`research-lifecycle`](../research-lifecycle/SKILL.md) to mark it `Completed`, archive it to `specs/researches/archive/`, and register it in `specs/steps.md`.

## 4. Hygiene, Commit, Merge & Worktree Cleanup
1. Remove any temporary scratch files created during the session and verify all edited relative markdown links resolve.
2. Commit using the [`AGENTS.md`](../../../AGENTS.md) trailer (`Spec: specs/archive/NN_<slug>.md` and `Model: <human-readable model name>`).
3. Confirm the `main` checkout is clean, then fast-forward or merge the feature branch into `main` (`git merge --no-edit <branch>`). Never push to a remote unless explicitly asked.
4. Delete the merged branch (`git branch -d <branch>`) after merging; only run `git worktree remove <path>` if working in a standalone dedicated feature worktree (leave IDE-managed worktrees untouched).
