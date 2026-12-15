---
name: spec-execute
description: >-
  Pick up an approved spec from specs/, isolate a worktree, verify drift,
  implement strictly within scope, and pass build and visual review gates.
---

# Specification Execution

Use [`specs/README.md`](../../../specs/README.md) for queue conventions, [`verification-and-linting`](../verification-and-linting/SKILL.md) for build/test/lint gates, and [`ui-visual-review`](../ui-visual-review/SKILL.md) for UI snapshots.

## 1. Queue Pickup & Worktree Isolation
1. If no spec path is specified, scan `specs/[0-9]*_*.md` in ascending `NN` order and pick the lowest-`NN` `**Status:** Approved` spec whose `Depends On` specs are all in `specs/archive/`.
2. Create or verify a dedicated git worktree and branch named `spec_<NN>_<short_slug>` (unless the user explicitly requested the current workspace), and report the worktree path and branch name upfront.
3. Update the spec header to `**Status:** In Progress` while implementing on the feature branch.

## 2. Pre-Flight Drift & Research Review
1. Before editing code, inspect all `Target Files`, referenced symbols, `Depends On` specs, linked `Parent Research`, and any sibling-research entrypoints consuming modified shared layers against current `main`.
2. Reconcile minor line-number or path moves inline; **stop and consult the user** if earlier waves or commits altered file ownership or behavior in a way that conflicts with the spec's design.

## 3. Scoped Implementation & Gates
1. **Before Baseline (UI Specs)**: Capture *Before* snapshots via [`ui-visual-review`](../ui-visual-review/SKILL.md) **before** modifying UI code.
2. **Strict Scope**: Implement only what the spec requires; avoid opportunistic refactors outside `Target Files`.
3. **Verification**: Run all affected platform builds, tests, and linters per [`verification-and-linting`](../verification-and-linting/SKILL.md) with zero new compiler warnings.
4. **After Visual Review (UI Specs)**: Capture *After* snapshots and present the Before/After comparison in a session artifact.
5. **Self-Review**: Audit the diff against every acceptance criterion, error/cancellation/deallocation paths, non-nullable APIs, zero structural `@Suppress`, cross-entrypoint smoke checks, and relevant domain skills.

## 4. Approval Stop Gate
Report exact verification commands/outcomes, worktree details, and visual comparisons, then **wait for explicit user approval** before running [`spec-complete`](../spec-complete/SKILL.md) (unless pre-authorized).
