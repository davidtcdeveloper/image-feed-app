# 115 — MCP Core Agent Backpressure & Protocol Hardening

* **Status:** Implemented (Final)
* **Related Archived Research:** [`apple_mcp_server_support.md`](../researches/archive/apple_mcp_server_support.md) *(Follow-up to Spec [`108`](108_core_agent_protocol_and_backpressure.md))*
* **Wave:** 1 *(parallel with `116`, `117`)*
* **Depends On:** None
* **Disjoint Ownership:** `core/agent/**`

## Overview / Problem
Post-implementation review of Spec `108` (`:core-agent`) identified several concurrency, backpressure, MCP protocol compatibility, input validation, and API invariant bugs:
1. Upstream Unsplash `429`/`403` cooldowns currently block `BackpressurePool.LOCAL_FAVORITES` (SQLite Favorites tools/resources).
2. `BackpressureController` has two semaphore permit-leak races (`withTimeoutOrNull(remainingBeforeAcquire) { semaphore.acquire(); true }` and `inboundQueue.send(ticket)` outside `try/finally` without `onUndeliveredElement`), an effective queue depth of `2 * queueCapacity + 1` (`65` instead of `32`), and an unbounded `ticket.ready.await()`.
3. `McpProtocolAdapter.run()` spawns per-request coroutines immediately inside `receiveFrames().collect` before backpressure admission, and uses `Channel.UNLIMITED` for `outboundFrames`.
4. `McpProtocolAdapter` negotiates `"2025-03-26"` for older clients without persisting the negotiated version and unconditionally emits `"type": "resource_link"` blocks (introduced in `2025-06-18`); `finally` teardown calls suspending `writerJob.join()` without `withContext(NonCancellable)`; duplicate concurrent request IDs overwrite `activeJobs[key]`; and `ToolFailure.errorCode` is dropped from `CallToolResult(isError = true)`.
5. `AgentInputValidator.DEFAULT_MAX_IMAGES = 0` causes `include_images: true` (omitting `max_images`) to silently return 0 images, and search/random enum parameters (`order_by`, `color`, `orientation`, `content_filter`) lack typed validation.
6. Dead/test-only symbols (`AgentCapabilityHandler`, `AgentRequest`, `BackpressureController.reportAppError`, `McpProtocolAdapter.currentLogLevel`) and 2 nullable internal/public APIs (`McpLogLevel.fromWireNameOrNull`, `McpFrameCodec.parseJsonOrNull`) violate `AGENTS.md` Invariant 3.

## Options Evaluated
| Area | Option A | Option B | Verdict |
| :--- | :--- | :--- | :---: |
| **Inbound Backpressure** | Admit/gate queued requests before launching unbounded coroutines + bounded `outboundFrames` | Keep `scope.launch` per line + `Channel.UNLIMITED` | **Option A** |
| **`2025-03-26` `resource_link` Gating** | Persist negotiated `protocolVersion` and emit `resource_link` only for `2025-06-18+` | Always emit `resource_link` | **Option A** |
| **`include_images: true` Default** | Default inline image cap to `1` (or `extractInlineImageLimit`) when `include_images = true` and `max_images` is omitted | Require callers to pass both flags | **Option A** |
| **Nullable Wire Parsers** | Replace `*OrNull` with sealed parse result types | Keep nullable return types | **Option A** *(required by `AGENTS.md`)* |

## Architecture / Workstreams
1. **`BackpressureController` Correctness & Local Isolation (`BackpressureController.kt`)**:
   * Gate `isCooldownActive()` checks (both pre-enqueue and post-acquire) to `pool != BackpressurePool.LOCAL_FAVORITES`.
   * Replace `withTimeoutOrNull(remainingBeforeAcquire) { semaphore.acquire(); true }` with a cancellation-safe acquire pattern so a timeout firing immediately after `semaphore.acquire()` succeeds always releases the permit.
   * Attach `onUndeliveredElement` / `try/finally` around `inboundQueue.send(ticket)` so cancellation never leaks an `activeSlots` permit.
   * Enforce exact `queueCapacity` (`32`) admission bound (instead of `2 * queueCapacity + 1 = 65`) and bound `ticket.ready.await()` by `queueWaitTimeout`.
   * Remove test-only `reportAppError` or wire it cleanly into production error reporting if needed.
2. **`McpProtocolAdapter` & `McpFrameCodec` Protocol & Backpressure (`McpProtocolAdapter.kt`, `McpFrameCodec.kt`, `JsonRpcModels.kt`)**:
   * Bound inbound admission prior to spawning per-request execution coroutines so slow/blocked pools apply backpressure to `receiveFrames()`, and replace `Channel.UNLIMITED` on `outboundFrames` with a bounded channel.
   * Store the negotiated `protocolVersion` from `initialize` and omit/degrade `resource_link` content blocks when the negotiated version is `"2025-03-26"` (emitting `resource_link` only on `"2025-06-18+"`).
   * Wrap `finally` teardown (`writerJob.join()`, `backpressureJob`) in `withContext(NonCancellable)`.
   * Reject duplicate in-flight request IDs with JSON-RPC `-32600` (`INVALID_REQUEST`) or isolate per-invocation tracking so `activeJobs[key]` is never overwritten silently.
   * Preserve `ToolFailure.errorCode` in MCP `CallToolResult(isError = true)` payloads.
   * Either wire `logging/setLevel` (`currentLogLevel()`) to structured MCP log notifications or remove unused log-level capability/state.
3. **Input Validation, Dead Code & Non-Nullable API Compliance (`AgentInputValidator.kt`, `AgentModels.kt`, `AgentCapabilityRegistry.kt`, `JsonRpcModels.kt`, `McpFrameCodec.kt`)**:
   * Update `AgentInputValidator` so `include_images = true` without explicit `max_images` defaults to `1` (or provide `extractInlineImageLimit(args)` defaulting `1`, clamped `1..MAX_MAX_IMAGES`, when `include_images = true`).
   * Add typed enum validators in `AgentInputValidator` for Unsplash `order_by`, `color`, `orientation`, and `content_filter`.
   * Remove dead `AgentCapabilityHandler` and `AgentRequest`.
   * Replace `McpLogLevel.fromWireNameOrNull` and `McpFrameCodec.parseJsonOrNull` with non-nullable sealed result types (`AGENTS.md` Invariant 3).
4. **Regression Tests (`core/agent/src/commonTest/**`)**:
   * Add unit tests covering: `LOCAL_FAVORITES` succeeding during Unsplash cooldown; zero semaphore permit leaks under timeout/cancellation; strict `queueCapacity` bound (`32`) and bounded `outboundFrames`; `2025-03-26` vs `2025-06-18` `resource_link` gating; duplicate in-flight request IDs; `ToolFailure.errorCode` preservation; `include_images: true` default limit; and enum validation.

## Target Files
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/backpressure/BackpressureController.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/backpressure/BackpressureController.kt)
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpProtocolAdapter.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpProtocolAdapter.kt)
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpFrameCodec.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpFrameCodec.kt)
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/JsonRpcModels.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/JsonRpcModels.kt)
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentInputValidator.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentInputValidator.kt)
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentModels.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentModels.kt)
* [`core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentCapabilityRegistry.kt`](../../core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentCapabilityRegistry.kt)
* `core/agent/src/commonTest/kotlin/com/example/imagefeed/core/agent/**`

## Wiki Impact
None *(deferred to Spec `121`)*.

## Skill Impact
None.

## Acceptance Criteria
- [x] `BackpressurePool.LOCAL_FAVORITES` succeeds even while upstream Unsplash cooldown is active.
- [x] `BackpressureController` has zero semaphore/slot permit leaks under `withTimeoutOrNull` or coroutine cancellation, enforces exact `queueCapacity` (`32`), and bounds `ticket.ready.await()` by `queueWaitTimeout`.
- [x] `McpProtocolAdapter` applies inbound backpressure before unbounded coroutine spawning, bounds `outboundFrames`, isolates `finally` teardown with `NonCancellable`, handles duplicate concurrent request IDs safely, preserves `ToolFailure.errorCode`, and gates `resource_link` output by negotiated MCP `protocolVersion` (`2025-03-26` vs `2025-06-18`).
- [x] `include_images: true` without `max_images` resolves to a positive default (`1`), and enum parameters (`order_by`, `color`, `orientation`, `content_filter`) are validated in `AgentInputValidator`.
- [x] Dead symbols (`AgentCapabilityHandler`, `AgentRequest`, unused log/cooldown helpers) and nullable internal/public functions (`fromWireNameOrNull`, `parseJsonOrNull`) are removed/replaced cleanly.
- [x] All `:core-agent` unit tests, `ktlintCheck`, `detekt`, and cross-platform compile checks pass with zero warnings.

## Verification Plan
* **Module Tests & Lint:** `./gradlew :core-agent:allTests :core-agent:ktlintCheck :core-agent:detektMetadataCommonMain --console=plain`
* **Cross-Platform Compile Check:** `./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64 :androidApp:assembleDebug --console=plain`

## Verification Record
* **Verified:**
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core-agent:testAndroidHostTest :core-agent:macosArm64Test :core-agent:ktlintCheck :core-agent:detektMetadataCommonMain --console=plain` -> `BUILD SUCCESSFUL` (zero warnings in `:core-agent`).
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64 :androidApp:assembleDebug --console=plain` -> `BUILD SUCCESSFUL`.
* **Unverified / Gaps:**
  * `:core-agent:allTests` skipped/failed on `:core-agent:iosSimulatorArm64Test` due to missing `ios_simulator_arm64` test SDK runtime on the host; Android host unit tests (`:core-agent:testAndroidHostTest`) and Apple `macosArm64Test` (`:core-agent:macosArm64Test`) passed, and `:shared:compileKotlinIosSimulatorArm64` compiled cleanly.
