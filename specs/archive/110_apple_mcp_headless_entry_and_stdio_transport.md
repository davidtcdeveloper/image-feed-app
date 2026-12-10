# 110 — Apple `--mcp` Headless Entry Point, POSIX `stdio` Transport & `scripts/mcp-server.sh` (`iosApp`, `macosApp`, `scripts/`)

* **Status:** Implemented (Final)
* **Parent Research:** [`apple_mcp_server_support.md`](../researches/archive/apple_mcp_server_support.md)
* **Wave:** 3
* **Depends On:** `109`
* **Disjoint Ownership:** `iosApp/iosApp/App/iOSApp.swift`, `iosApp/iosApp/MCP/**` *(new)*, `iosApp/iosAppTests/McpHeadlessTests.swift` *(new)*, `scripts/mcp-server.sh` *(new)*, `wiki/architecture-and-modules.md`, `wiki/business-rules.md`, `.agents/skills/verification-and-linting/SKILL.md`

## Overview / Problem
With `:core-agent` (Spec `108`) and `:shared` `AgentGraph` + `McpServerBridge` (Spec `109`) in place, `iosApp` and `macosApp` need a thin headless Swift entry point that intercepts `--mcp` before `IOSApp.main()` / `IOSAppModern.main()` boots SwiftUI or WindowServer, isolates POSIX `stdout` (`fd 1`) so stray logs never corrupt NDJSON-RPC 2.0 framing, and provides an auto-approvable `./scripts/mcp-server.sh` wrapper for both `macosApp --mcp` and `xcrun simctl spawn` `iosApp --mcp`.

## Architecture / Workstreams
1. **Pre-GUI Entry Interception (`iosApp/iosApp/App/iOSApp.swift`)**:
   * In `AppleAppEntryPoint.main()`, check `CommandLine.arguments.contains("--mcp")` *before* branching into `IOSAppModern.main()` or `IOSApp.main()`.
   * Invoke `McpHeadlessRunner.run()` and exit deterministically via `Foundation.exit(exitCode)` without constructing SwiftUI scenes, `AppDependencies.live`, `MetroHelper.shared`, or `ImageMemoryCache`.
2. **POSIX `stdio` Isolation & Transport (`iosApp/iosApp/MCP/PosixStdioTransport.swift`, `McpHeadlessRunner.swift`)**:
   * Immediately on `--mcp` startup, duplicate `STDOUT_FILENO` (`let protocolFd = dup(STDOUT_FILENO)`) and redirect `fd 1` to `stderr` (`dup2(STDERR_FILENO, STDOUT_FILENO)`) so any `print()`, `NSLog`, Ktor, or SQLite diagnostic output goes strictly to `stderr`.
   * Read newline-delimited UTF-8 frames from `STDIN_FILENO` on a dedicated background reader, forward them to `McpServerBridge`, and write outbound NDJSON frames atomically to `protocolFd` with explicit `fflush` / `write` loop handling `EINTR`.
   * Handle `EOF` on `stdin` cleanly with `exitCode = 0`, cancelling active Kotlin coroutine jobs cleanly.
   * Keep the Swift shell thin (< ~150 lines across `iosApp/iosApp/MCP/`) with zero business logic, zero hardcoded UI strings, and zero Swift 6 concurrency warnings on both iOS and macOS targets.
3. **Auto-Approvable CLI Wrapper (`scripts/mcp-server.sh`)**:
   * Create `scripts/mcp-server.sh` (executable `chmod +x`) supporting positional subcommands (`macos`, `ios-sim`) and optional `--binary` / `--udid` flags (matching `scripts/ui-snapshot.sh` conventions so `VAR=...` and DerivedData discovery stay encapsulated inside `scripts/` per `AGENTS.md` Invariant 3).
   * For `ios-sim`: discover the booted Simulator UDID, resolve `iosApp.app` binary and app Data container via `xcrun simctl get_app_container <udid> com.example.imagefeed.iosApp data`, export `SIMCTL_CHILD_IMAGEFEED_DATA_DIR`, and `exec xcrun simctl spawn <udid> <iosApp.app/iosApp> --mcp`.
   * For `macos`: locate `macosApp.app/Contents/MacOS/macosApp` from DerivedData (or `--binary`) and `exec` it with `--mcp`.
4. **Tests & End-to-End Smoke Verification (`iosApp/iosAppTests/McpHeadlessTests.swift`)**:
   * Add Swift unit/integration tests covering `PosixStdioTransport` FD isolation (verifying `print()` writes to `stderr` while protocol frames write to `protocolFd`), `stdin` EOF clean shutdown, and `McpHeadlessRunner` handshake (`initialize` -> `tools/list`) without initializing `AppDependencies.live`.
   * Run live CLI smoke tests piping `initialize` + `tools/list` + `list_favorites` into `macosApp --mcp` and `iosApp --mcp` (via `./scripts/mcp-server.sh`).

## Target Files
* `iosApp/iosApp/App/iOSApp.swift`
* `iosApp/iosApp/MCP/McpHeadlessRunner.swift` *(new)*
* `iosApp/iosApp/MCP/PosixStdioTransport.swift` *(new)*
* `iosApp/iosAppTests/McpHeadlessTests.swift` *(new)*
* `scripts/mcp-server.sh` *(new)*
* `wiki/architecture-and-modules.md`
* `wiki/business-rules.md`
* `.agents/skills/verification-and-linting/SKILL.md` *(if adding `scripts/mcp-server.sh` smoke-test command)*

## Wiki Impact
[Architecture & Modules](../../wiki/architecture-and-modules.md) (document `:core-agent`, `AgentGraph`, and Apple `--mcp` headless mode), [Business Rules](../../wiki/business-rules.md) (document MCP read-only scope, rate-limit/backpressure caps, and zero-download-tracking rule).

## Skill Impact
[Verification & Linting](../../.agents/skills/verification-and-linting/SKILL.md) (document `./scripts/mcp-server.sh` CLI smoke command if helpful).

## Acceptance Criteria
- [x] `AppleAppEntryPoint.main()` intercepts `--mcp` before SwiftUI/UIKit/AppKit initialization and never touches `AppDependencies.live` or `MetroHelper.shared`.
- [x] `PosixStdioTransport` isolates `STDOUT_FILENO` via `dup`/`dup2`, routing stray `print`/`NSLog` to `stderr` while emitting valid NDJSON-RPC 2.0 frames on the original `stdout` fd.
- [x] `scripts/mcp-server.sh macos` and `scripts/mcp-server.sh ios-sim` (with `SIMCTL_CHILD_IMAGEFEED_DATA_DIR`) complete `initialize` -> `tools/list` -> `list_favorites` and exit `0` on `stdin` EOF.
- [x] `iosApp`, `macosApp`, `iosAppTests`, and `macosAppTests` build and pass with zero Swift 6 warnings.

## Verification Record
* **Verified:**
  * `swiftformat --lint iosApp/iosApp/MCP iosApp/iosApp/App/iOSApp.swift iosApp/iosAppTests/McpHeadlessTests.swift` — `0/4` files require formatting.
  * `swiftlint lint iosApp/iosApp/MCP iosApp/iosApp/App/iOSApp.swift iosApp/iosAppTests/McpHeadlessTests.swift` — `0` violations in `4` files.
  * `xcodebuild build-for-testing -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' CODE_SIGNING_ALLOWED=NO` — `** TEST BUILD SUCCEEDED **`, `0` warnings.
  * `xcodebuild build-for-testing -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1B214EFF-707E-4B1C-82C1-998FE6226C59' CODE_SIGNING_ALLOWED=NO` — `** TEST BUILD SUCCEEDED **`, `0` warnings.
  * `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' CODE_SIGNING_ALLOWED=NO -quiet` — exited `0` (full `macosAppTests` suite including `McpHeadlessTests`).
  * `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1B214EFF-707E-4B1C-82C1-998FE6226C59' CODE_SIGNING_ALLOWED=NO -quiet` — exited `0` (full `iosAppTests` suite including `McpHeadlessTests`).
  * `./gradlew :shared:allTests :androidApp:assembleDebug ktlintCheck detekt --quiet` — exited `0`.
  * `./scripts/mcp-server.sh ios-sim` live CLI smoke test with sequential `initialize` → `notifications/initialized` → `tools/list` → `list_favorites` (empty DB `total: 0` and populated Simulator DB `total: 1`) & `get_favorite` — exited `0` with clean NDJSON stdout.
* **Unverified / Gaps:**
  * `iosAppUITests` was not executed (no UI views were modified).
  * Non-blocking `O_NONBLOCK` `EAGAIN` handling on `outputFd` in `PosixStdioTransport.writeFrame(line:)` (standard `stdio` pipes are blocking).
  * Unpaced pipelined-burst ordering in upstream `:core-agent` `McpProtocolAdapter.launchRequest()` (Spec `108`, logged as `ISS-014` in `wiki/issue-log.md`).

## Verification Plan
* **XcodeGen & Apple Builds/Tests**: `xcodegen generate --spec iosApp/project.yml`, `xcodebuild` build & test for `iosApp` and `macosApp` (including `McpHeadlessTests`).
* **Kotlin/Gradle Parity**: `./gradlew :shared:allTests :androidApp:assembleDebug ktlintCheck detekt`.
* **CLI Smoke Tests**: Pipe `initialize` + `tools/list` + `list_favorites` JSON-RPC frames to `./scripts/mcp-server.sh macos` and `./scripts/mcp-server.sh ios-sim` and assert valid NDJSON responses with zero stray stdout logs.
