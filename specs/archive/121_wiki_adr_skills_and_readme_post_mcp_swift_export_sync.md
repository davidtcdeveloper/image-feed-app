# 121 — Wiki, ADR, Skills & README Post-MCP / Swift Export Sync

* **Status:** Implemented (Final)
* **Related Archived Research:** [`apple_mcp_server_support.md`](../researches/archive/apple_mcp_server_support.md), [`swift_export_migration_plan.md`](../researches/archive/swift_export_migration_plan.md)
* **Wave:** 4
* **Depends On:** `117`, `118`, `119`, `120`
* **Disjoint Ownership:** `wiki/*.md`, `.agents/skills/*/SKILL.md`, `README.md`

## Overview / Problem
Living documentation (`wiki/*.md`), agent skills (`.agents/skills/*/SKILL.md`), and `README.md` drifted during the rapid implementation of Headless Apple MCP (`Specs 108–110`) and the Kotlin Swift Export migration (`Specs 111–114`), and will also need to reflect the tightenings landed in Specs `115`–`120`:
* **`wiki/architecture-and-modules.md`:** Mermaid graph omits `:core-agent`; Section 5 cites `Metro 1.6.0` (now `1.6.1`), `15` modules / `14/15` (now `16`), and `KSP 2.3.6` (now `2.3.15`); Section 4 omits `descriptionText`, `KotlinExportAliases` / `ExportedKotlinPackages.*`, retained `@HiddenFromObjC` on the 5 `:feature-*` `@BindingContainer`s, and Spec `120` Swift Export visibility outcomes.
* **`wiki/business-rules.md`:** Claims *"6 resource templates"* (actually 2 static resources + 4 templates) and *"typed MCP JSON-RPC errors"* (`tools/call` domain failures return `CallToolResult(isError = true)` rather than JSON-RPC `error` objects).
* **`wiki/adr-index.md`:** `ADR-05`, `ADR-10`, and `ADR-13` still describe ObjC static frameworks, and no ADRs record the Headless Apple MCP Server (`Specs 108–110`, `115`, `118–119`) or Kotlin Swift Export Migration (`Specs 111–114`, `116–117`, `120`).
* **`wiki/design-systems-and-navigation.md` & `wiki/performance-and-memory.md`:** Still cite `iOS 17+` / `macOS 14+` / `iPadOS 17+` / `OS 17–25` and static `WidgetShared.framework`.
* **`wiki/issue-log.md`:** `ISS-006` requires status update based on Spec `120`'s empirical KSP `2.3.15` Gradle Isolated Projects test.
* **Skills & `README.md`:** `.agents/skills/verification-and-linting/SKILL.md` omits `iosApp/WidgetExtension` from `swiftlint` and does not reference `scripts/xcode-embed-swift-export.sh`; `ios-glass-design/SKILL.md` references `iOS 17+`/`macOS 14+` and `#unavailable(iOS 18.0)`; `kmp-architecture/SKILL.md` cites static `shared` framework; `README.md` cites `iOS 17+`/`macOS 14+`, static frameworks, and omits `:core-agent`/`:shared-widget`.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Dedicated Wave 4 Doc/Skill Sync Spec** | Consolidate all wiki, ADR, skill, and README updates after code waves `115`–`120` settle | **Selected** *(prevents merge conflicts and ensures wiki reflects Spec `120`'s final Swift Export behavior)* |
| **B. Per-Spec Incremental Wiki Edits** | Edit `wiki/` across every Wave 1–3 spec | Rejected *(breaks disjoint worktree ownership across parallel waves)* |

## Architecture / Workstreams
1. **Living Wiki Synchronization (`wiki/*.md`)**:
   * Update `wiki/architecture-and-modules.md`: add `:core-agent` to the Mermaid dependency graph; refresh module counts (`16` modules) and plugin versions (`Metro 1.6.1`, `KSP 2.3.15`); document `descriptionText`, `KotlinExportAliases` / `ExportedKotlinPackages.*`, retained `@HiddenFromObjC` on the 5 `:feature-*` `@BindingContainer`s, and Spec `120` Swift Export surface rules.
   * Update `wiki/business-rules.md`: fix *"2 static resources + 4 resource templates"* and distinguish JSON-RPC protocol errors vs `CallToolResult(isError = true)`.
   * Update `wiki/adr-index.md`: add ADRs for Headless Apple MCP Server and Kotlin Swift Export Migration, and annotate/update superseded static ObjC framework notes in `ADR-05`, `ADR-10`, and `ADR-13`.
   * Update `wiki/design-systems-and-navigation.md` and `wiki/performance-and-memory.md`: replace `iOS 17+` / `macOS 14+` / `iPadOS 17+` / `OS 17–25` and static `WidgetShared.framework` references with `iOS 18+` / `macOS 15+` / `OS 18–25` and Swift Export.
   * Update `wiki/issue-log.md`: update `ISS-006` using Spec `120`'s empirical KSP `2.3.15` Isolated Projects test outcome.
2. **Skills & `README.md` Alignment (Enforcing `AGENTS.md` Skill Anti-Bloat Policy)**:
   * `.agents/skills/verification-and-linting/SKILL.md`: include `iosApp/WidgetExtension` in Swift lint/format commands and reference `scripts/xcode-embed-swift-export.sh`.
   * `.agents/skills/ios-glass-design/SKILL.md`: update minimum OS targets (`iOS 18+`/`macOS 15+`) and remove obsolete `#unavailable(iOS 18.0)` guidance.
   * `.agents/skills/kmp-architecture/SKILL.md`: replace static `shared` framework references with Kotlin Swift Export modules.
   * `README.md`: update minimum OS versions (`iOS 18+`, `macOS 15+`), module architecture (`:core-agent`, `:shared-widget`), and Swift Export notes.
   * Keep skills concise and imperative with zero duplicated wiki prose or boilerplate blocks, and keep `AGENTS.md` under 75 lines.
3. **Repository Branch Hygiene**:
   * Verify and remove stale local branch `swift_export_migration_plan` (`1eef25d`) once confirmed fully merged/archived.

## Target Files
* [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md)
* [`wiki/business-rules.md`](../../wiki/business-rules.md)
* [`wiki/adr-index.md`](../../wiki/adr-index.md)
* [`wiki/design-systems-and-navigation.md`](../../wiki/design-systems-and-navigation.md)
* [`wiki/performance-and-memory.md`](../../wiki/performance-and-memory.md)
* [`wiki/issue-log.md`](../../wiki/issue-log.md)
* [`.agents/skills/verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md)
* [`.agents/skills/ios-glass-design/SKILL.md`](../../.agents/skills/ios-glass-design/SKILL.md)
* [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md)
* [`README.md`](../../README.md)

## Wiki Impact
Updates `architecture-and-modules.md`, `business-rules.md`, `adr-index.md`, `design-systems-and-navigation.md`, `performance-and-memory.md`, and `issue-log.md`.

## Skill Impact
Updates `verification-and-linting`, `ios-glass-design`, and `kmp-architecture` (`SKILL.md` files only; lean imperative rules).

## Acceptance Criteria
- [x] All 6 `wiki/*.md` pages accurately match `HEAD` code, module count (`17` subprojects), plugin versions, MCP resource/error contracts, ADRs, OS deployment targets (`iOS 18+`/`macOS 15+`), and `ISS-006` status.
- [x] Updated skills stay lean under `AGENTS.md` Skill Anti-Bloat Policy (`verification-and-linting`, `ios-glass-design`, `kmp-architecture`) and `README.md` reflects current targets and modules.
- [x] All markdown links resolve cleanly and `AGENTS.md` remains under 75 lines.
- [x] Stale local branch `swift_export_migration_plan` is verified merged and cleaned up.

## Verification Record
- **Verified:**
  - `wc -l AGENTS.md` — `62` lines (< 75).
  - `grep -rnE "iOS 17|macOS 14|WidgetShared\.framework|shared\.framework|KSP 2\.3\.6|Metro 1\.6\.0" wiki/architecture-and-modules.md wiki/business-rules.md wiki/design-systems-and-navigation.md wiki/performance-and-memory.md .agents/skills/ README.md` — `NO_STALE_REFS`.
  - `git branch --merged main | grep swift_export_migration_plan` confirmed merged; deleted via `git branch -d swift_export_migration_plan`.
  - Pre-commit markdown/doc hygiene hook verified all relative markdown links in modified `wiki/*.md`, `.agents/skills/*/SKILL.md`, `README.md`, and `specs/archive/121_*.md`.
- **Unverified / Gaps:**
  - None.

## Verification Plan
* **Markdown Link & Line-Count Check:** Verify every relative link in modified `wiki/*.md`, `.agents/skills/*/SKILL.md`, and `README.md`, and confirm `wc -l AGENTS.md` < 75.
* **Documentation Consistency Check:** `grep` across `wiki/`, `.agents/skills/`, and `README.md` for stale `iOS 17`, `macOS 14`, `WidgetShared.framework`, `shared.framework`, `KSP 2.3.6`, or `Metro 1.6.0` references.
