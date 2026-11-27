---
name: session-issue-capture
description: >-
  Post-session capture of systemic conflicts, documentation drift, skill gaps,
  code inconsistencies, and tooling friction into wiki/issue-log.md.
---

# Post-Session Issue Capture

This skill **only captures** newly discovered systemic friction into [`wiki/issue-log.md`](../../../wiki/issue-log.md) before session end or commit. Evaluation and resolution happen manually via [`issue-log-resolution`](../issue-log-resolution/SKILL.md).

## 1. Capture Filter (Signal vs. Noise)

Only log issues that are **systemic, recurring, or unresolved**:
- **DO log**:
  - `wiki-drift`: Contradictions between `wiki/*.md`, `README.md`, and the codebase.
  - `skill-gap`: Missing, outdated, duplicated, or bloated rules/paths in `.agents/skills/*/SKILL.md`.
  - `code-inconsistency`: Architectural boundary violations, legacy shims, or deferred defects discovered out of scope.
  - `tooling-friction`: Repeated Gradle, XcodeGen, `xcodebuild`, Metro, or linter traps not yet documented.
  - `verification-gap`: Systemic or recurring blind spots surfaced in spec `Unverified / Gaps` records.
- **DO NOT log**:
  - Transient typos or errors introduced and resolved within the same session.
  - Tasks already tracked in an active `specs/NN_*.md` document.
  - Items closed under `## Dismissed Issues` in [`wiki/issue-log.md`](../../../wiki/issue-log.md) unless circumstances changed.

## 2. Logging Protocol

1. Check `## Open Issues` and `## Dismissed Issues` in [`wiki/issue-log.md`](../../../wiki/issue-log.md) to avoid duplicates; append evidence to an existing `[OPEN]` entry if the root cause matches.
2. Assign the next sequential `ISS-NNN` ID under `## Open Issues` using the template in [`wiki/issue-log.md`](../../../wiki/issue-log.md).
3. Include exact observed file paths, symbol names, or failing commands without pasting multi-line code snippets.
