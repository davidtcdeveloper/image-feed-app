---
name: spec-approve
description: >-
  Approve authored draft spec(s) in specs/, verify collision-safe IDs against
  main, commit, merge into main, and clean up the authoring worktree.
---

# Specification Approval & Merge

Follow [`specs/README.md`](../../../specs/README.md) for canonical statuses and [`AGENTS.md`](../../../AGENTS.md) for commit trailers.

## 1. Validate Draft Spec(s)
1. Confirm each target spec in `specs/` is `**Status:** Draft` (or ready for approval) and has no unresolved placeholders.
2. Verify `Depends On`, `Target Files`, `Wiki Impact`, `Skill Impact`, and repository-relative markdown links are accurate against current `main`.

## 2. Pre-Merge ID & Reference Check
1. Inspect `git ls-tree --name-only main specs/ specs/archive/` and `main:specs/steps.md`.
2. If another branch claimed `NN` on `main` concurrently, renumber the spec filename, `# Specification NN:` heading, any intra-wave `Depends On` or parent research `Child Specs` links, and the commit message before committing.

## 3. Approve Without Implementing
1. On explicit user approval, update each spec header to `**Status:** Approved`.
2. **Stop before coding**: do not edit production code or start [`spec-execute`](../spec-execute/SKILL.md) unless the user explicitly requested implementation too.

## 4. Commit, Merge & Worktree Cleanup
1. Stage only the approved spec file(s) (and any updated `specs/researches/` `Child Specs` links) and commit using the [`AGENTS.md`](../../../AGENTS.md) trailer (`Spec: specs/NN_<slug>.md` + `Model: <human-readable model name>`).
2. Confirm the `main` checkout is clean, then merge the feature branch into `main` (`git merge --no-edit <branch>`). Never push to a remote unless explicitly asked.
3. Delete the merged branch (`git branch -d <branch>`) after merging; only run `git worktree remove <path>` if working in a standalone dedicated authoring worktree (leave IDE-managed worktrees untouched).
