# 119 — Apple MCP POSIX Transport, Runner & CLI Wrapper Hardening

* **Status:** Implemented (Final)
* **Related Archived Research:** [`apple_mcp_server_support.md`](../researches/archive/apple_mcp_server_support.md) *(Follow-up to Spec [`110`](110_apple_mcp_headless_entry_and_stdio_transport.md))*
* **Wave:** 2 *(parallel with `118`)*
* **Depends On:** `115`
* **Disjoint Ownership:** `shared/src/commonMain/kotlin/com/example/imagefeed/agent/McpServerBridge.kt`, `iosApp/iosApp/MCP/**`, `scripts/mcp-server.sh`, `iosApp/iosAppTests/McpHeadlessTests.swift`

## Overview / Problem
Review of Spec `110` identified reliability, error-reporting, and runtime gaps across the Apple headless runner, POSIX `stdio` transport, `McpServerBridge`, `scripts/mcp-server.sh`, and `McpHeadlessTests.swift`:
1. **Signal, FD & POSIX error handling:** Neither `McpHeadlessRunner.swift` nor `PosixStdioTransport.swift` installs `signal(SIGPIPE, SIG_IGN)` or `SIGINT`/`SIGTERM` handlers; `protocolFd` omits `FD_CLOEXEC`; `Darwin.write` errors are silently ignored; `readBuffer` has no max line cap; `bytesRead < 0` I/O errors are treated as clean EOF (`exit 0`); invalid UTF-8 decodes to `""` (silently skipped instead of returning JSON-RPC `-32700`); and `Darwin.read()` blocks uninterruptibly on `Dispatchers.IO`.
2. **`scripts/mcp-server.sh` selection bugs:** Always prefers `Debug` over newer `Release` builds, omits `Release-iphonesimulator`, and `find_booted_simulator_udid()` does not filter for `iOS` runtimes (risking selection of a booted watchOS/tvOS/visionOS simulator).
3. **Test & post-Swift-Export live CLI gaps:** `McpHeadlessTests.swift` still uses `as?`/`is` instead of `.sealedType()` on `McpInboundFrame` and reads `toolsLine` only after runner exit (assuming `< 64 KB` pipe buffer); additionally, live `./scripts/mcp-server.sh macos` and `ios-sim` CLI execution has not been smoke-tested on `HEAD` since Spec `113` migrated `:shared` to Swift Export.

## Options Evaluated
| Area | Option A | Option B | Verdict |
| :--- | :--- | :--- | :---: |
| **Interruptible Stdin Read** | Use `Darwin.poll()` with short timeout / shutdown pipe in `PosixStdioTransport` | Keep uninterruptible blocking `Darwin.read()` | **Option A** |
| **Invalid UTF-8 & I/O Error Framing** | Add sealed `McpInboundFrame` variants (`InvalidEncoding` / `ReadError`) mapped cleanly in `McpServerBridge` | Return `""` / `EndOfStream` silently | **Option A** |

## Architecture / Workstreams
1. **POSIX Transport & Runner Hardening (`McpHeadlessRunner.swift`, `PosixStdioTransport.swift`, `McpServerBridge.kt`)**:
   * Ignore `SIGPIPE` (`signal(SIGPIPE, SIG_IGN)`) and wire `SIGINT`/`SIGTERM` dispatch sources for graceful shutdown and non-zero exit when write/read I/O fails.
   * Set `FD_CLOEXEC` via `fcntl` on `protocolFd`; propagate `Darwin.write` failures instead of breaking silently.
   * Cap `readBuffer` max line length (e.g., 1 MiB) and emit a clean error/close rather than growing unboundedly.
   * Distinguish `bytesRead < 0` I/O errors from clean EOF and emit an explicit `McpInboundFrame` error/invalid-UTF-8 variant so `McpProtocolAdapter` returns JSON-RPC `-32700` Parse Error instead of silently dropping corrupted frames.
   * Replace blocking `Darwin.read()` with interruptible `Darwin.poll()` (or wakeup self-pipe) integrated with `McpServerBridge` cancellation.
2. **`scripts/mcp-server.sh` Discovery & Runtime Filtering**:
   * Compare mtimes across both `Debug` and `Release` (and `Debug-iphonesimulator` / `Release-iphonesimulator`) to pick the newest build instead of blindly preferring `Debug`.
   * Filter `find_booted_simulator_udid()` strictly to `com.apple.CoreSimulator.SimRuntime.iOS-*` runtimes.
3. **Test & Live CLI Verification (`McpHeadlessTests.swift` + CLI Smoke Tests)**:
   * Switch `McpHeadlessTests.swift` casts on `McpInboundFrame` to exhaustive `.sealedType()`.
   * Read `toolsLine` before `wait(for: [exitCodeExpectation])` so responses >64 KB cannot deadlock the test pipe.
   * Add regression tests for invalid UTF-8 (`-32700`), oversized line rejection, and read/write failure exit status.
   * Run live `./scripts/mcp-server.sh macos` and `./scripts/mcp-server.sh ios-sim` handshake + concurrent burst smoke checks on `HEAD` (verifying `SIMCTL_CHILD_IMAGEFEED_DATA_DIR`).

## Target Files
* [`shared/src/commonMain/kotlin/com/example/imagefeed/agent/McpServerBridge.kt`](../../shared/src/commonMain/kotlin/com/example/imagefeed/agent/McpServerBridge.kt)
* [`iosApp/iosApp/MCP/McpHeadlessRunner.swift`](../../iosApp/iosApp/MCP/McpHeadlessRunner.swift)
* [`iosApp/iosApp/MCP/PosixStdioTransport.swift`](../../iosApp/iosApp/MCP/PosixStdioTransport.swift)
* [`scripts/mcp-server.sh`](../../scripts/mcp-server.sh)
* [`iosApp/iosAppTests/McpHeadlessTests.swift`](../../iosApp/iosAppTests/McpHeadlessTests.swift)

## Wiki Impact
None *(deferred to Spec `121`)*.

## Skill Impact
None *(deferred to Spec `121`)*.

## Acceptance Criteria
- [x] `SIGPIPE` is ignored, `FD_CLOEXEC` is set on `protocolFd`, `SIGINT`/`SIGTERM` shut down cleanly, and read/write POSIX errors propagate as non-zero exit codes rather than silent EOF.
- [x] Oversized lines and invalid UTF-8 are handled deterministically (invalid UTF-8 yields JSON-RPC `-32700`), and `readNextFrame()` unblocks cleanly on cancellation.
- [x] `scripts/mcp-server.sh` picks the newest `Debug`/`Release` binary and filters `find_booted_simulator_udid()` to `iOS` runtimes.
- [x] `McpHeadlessTests` uses `.sealedType()`, reads `toolsLine` concurrently, and passes new error-path unit tests on both `iosApp` and `macosApp`.
- [x] Live CLI smoke checks pass for `./scripts/mcp-server.sh macos` and `./scripts/mcp-server.sh ios-sim`.

## Verification Record
- **Verified:**
  - `./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64 :androidApp:assembleDebug` — `BUILD SUCCESSFUL`
  - `./gradlew :shared:ktlintCheck` — `BUILD SUCCESSFUL`
  - `swiftformat --lint iosApp/iosApp/MCP iosApp/iosAppTests/McpHeadlessTests.swift` — `0/3 files require formatting`
  - `swiftlint lint iosApp/iosApp/MCP iosApp/iosAppTests/McpHeadlessTests.swift` — `0 violations, 0 serious`
  - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' -only-testing:macosAppTests/McpHeadlessTests test CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **`
  - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,id=1AD999B0-C062-4743-B69C-851B255C1FCC' -only-testing:iosAppTests/McpHeadlessTests test CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **` (8 tests, 0 failures)
  - Live `./scripts/mcp-server.sh macos` and `./scripts/mcp-server.sh ios-sim` piped with `initialize`, `notifications/initialized`, `tools/list`, and two `list_favorites` calls — exited `0` with valid NDJSON responses.
- **Unverified / Gaps:**
  - `SIGINT`/`SIGTERM` delivery to `McpHeadlessRunner.run()` was verified by code inspection and `PosixStdioTransport.cancel()` unit test, not by sending a live OS signal to a running CLI process.

## Verification Plan
* **Kotlin & Apple Builds/Tests:** `./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64 :androidApp:assembleDebug`, `xcodebuild` `test` for `McpHeadlessTests` on `iosApp` and `macosApp`.
* **Swift Format & Lint:** `swiftformat --lint iosApp/iosApp/MCP iosApp/iosAppTests/McpHeadlessTests.swift` and `swiftlint lint iosApp/iosApp/MCP iosApp/iosAppTests/McpHeadlessTests.swift`.
* **Live CLI Smoke Check:** `./scripts/mcp-server.sh macos` and `./scripts/mcp-server.sh ios-sim` with `initialize` + `notifications/initialized` + `tools/list` + `list_favorites` + burst check.
