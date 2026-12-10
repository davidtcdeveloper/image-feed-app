# 108 — Protocol-Agnostic Agent Core, Backpressure Engine & MCP JSON-RPC Router (`:core-agent`)

* **Status:** Implemented (Final)
* **Parent Research:** [`apple_mcp_server_support.md`](../researches/apple_mcp_server_support.md)
* **Wave:** 1 (parallel with 111)
* **Depends On:** None
* **Disjoint Ownership:** `settings.gradle.kts`, `core/agent/**` *(new module)*

## Overview / Problem
To expose Unsplash Image Feed capabilities over the Model Context Protocol (MCP) without coupling business capabilities to a specific transport or third-party MCP SDK, we need a pure Kotlin Multiplatform module (`:core-agent`) containing:
1. Protocol-agnostic capability contracts, input validators, and sealed response models (`AgentToolDefinition`, `AgentResourceTemplate`, `AgentRequest`, `AgentResponse`, `AgentContent`).
2. A layered `BackpressureController` that prevents quota exhaustion, OOM image spikes, and `stdout` frame corruption under parallel LLM tool bursts.
3. A spec-compliant `McpProtocolAdapter` implementing JSON-RPC 2.0 and MCP (`2025-06-18` / `2025-03-26`) over a minimal `FrameTransport` port.

## Options Evaluated
| Option | Approach | Verdict | Rationale |
| :--- | :--- | :---: | :--- |
| **A. Swift-only `swift-sdk`** | Implement MCP server in Swift inside `iosApp` | Rejected | Violates `AGENTS.md` Invariant 1; duplicates DTOs/validation; adds SwiftPM to a zero-SPM `project.yml`. |
| **B. Direct `kotlin-sdk-server` coupling** | Depend on `io.modelcontextprotocol:kotlin-sdk-server` in `:core-agent` | Rejected | Risks Kotlin `2.4.21` / Ktor `3.6.1` native ABI conflicts and couples Layer 1 contracts to MCP SDK types. |
| **C. Pure KMP `:core-agent` + `McpProtocolAdapter`** | `imagefeed.kmp.library` + `kotlinx.serialization.json` with `FrameTransport` port | **Selected** | Zero new third-party dependencies; protocol-agnostic Layer 1; testable in `commonTest` across Android, iOS, and macOS. |

## Architecture / Workstreams
1. **Gradle Module Setup (`settings.gradle.kts`, `core/agent/build.gradle.kts`)**:
   * Register `include(":core-agent")` with `project(":core-agent").projectDir = file("core/agent")` in `settings.gradle.kts`.
   * Apply `libs.plugins.imagefeed.kmp.library` and `libs.plugins.kotlin.serialization` with `android { namespace = "com.example.imagefeed.core.agent" }`.
   * Depend **only** on `implementation(project(":core-model"))` (or `api(project(":core-model"))` for `AppError`), `implementation(libs.kotlinx.coroutines.core)`, and `implementation(libs.kotlin.serialization.json)`—never `:core-mvi`, `:core-database`, `:core-network`, or any `:feature-*` module.
2. **Layer 1 — Protocol-Agnostic Capability Contracts (`com.example.imagefeed.core.agent.contract`)**:
   * Define strictly non-nullable models (`AgentToolDefinition`, `AgentToolAnnotations` with `readOnlyHint = true`, `destructiveHint = false`, `idempotentHint = true`, `AgentResourceDefinition`, `AgentResourceTemplate`, `AgentRequest`, `AgentResponse`, and sealed `AgentContent`: `StructuredText`, `InlineImage`, `ResourceLink`).
   * Define `AgentCapabilityHandler` / `AgentCapabilityRegistry` interfaces so `:shared` can register tools and resources declaratively without referencing JSON-RPC types.
   * Implement strict input validators (`AgentInputValidator`):
     * ID validation (`photo_id`, `collection_id`): `^[A-Za-z0-9_-]{1,64}$` (preventing path-segment injection).
     * Numeric clamping: `page >= 1`, `per_page` (`1..20`, default `10`), `count` (`1..10`, default `1`), `max_images` (`0..3`, default `0`), `image_width_px` (`64..1024`, default `512`), `quality` (`10..85`, default `75`), `limit` (`1..50`, default `20`), `offset >= 0`.
3. **Layer 1 — `BackpressureController` (`com.example.imagefeed.core.agent.backpressure`)**:
   * **Bounded Inbound Queue (`Channel(capacity = 32, BufferOverflow.SUSPEND)`)** + monotonic `10.seconds` queue-wait timeout (`TimeSource.WithComparableMarks` injected for deterministic `TestTimeSource` testing). Expired queued requests fail cleanly with a structured tool error (`isError = true`).
   * **Segmented `Semaphore` Pools** (never `limitedParallelism` for suspending I/O):
     * `unsplashMetadata`: `Semaphore(permits = 3)`
     * `imageFetch`: `Semaphore(permits = 2)`
     * `localFavorites`: `Semaphore(permits = 2)`
   * **Rate-Limit Cooldown Gate:** On `AppError.Server(429)` or `AppError.Server(403)`, open a `15.seconds` monotonic cooldown gate (serialized via `Dispatchers.Default.limitedParallelism(1)`, zero `Mutex`) so queued calls fail fast without burning Unsplash quota.
4. **Layer 2 — `FrameTransport` & `McpProtocolAdapter` (`com.example.imagefeed.core.agent.mcp`)**:
   * Define `FrameTransport` (`fun receiveFrames(): Flow<String>`, `suspend fun sendFrame(line: String)`).
   * Implement `McpProtocolAdapter` handling NDJSON-RPC 2.0 framing:
     * Lifecycle & negotiation: `initialize` (`"2025-06-18"` and `"2025-03-26"`), `notifications/initialized`, `ping`, `tools/list`, `tools/call`, `resources/list`, `resources/templates/list`, `resources/read`, `notifications/cancelled`, `logging/setLevel`.
     * Pre-initialization gating: reject operational methods before `initialize` completes (while allowing `ping`).
     * Cancellation tracking: maintain active `RequestId -> Job` map on `Dispatchers.Default.limitedParallelism(1)` so `notifications/cancelled` cancels the running coroutine `Job` and frees `Semaphore` permits.
     * Error separation: JSON-RPC protocol errors (`-32700`, `-32600`, `-32601`, `-32602`) return JSON-RPC `error` objects; domain/`AppError` failures return `CallToolResult(isError = true, content = [...])`.

## Target Files
* `settings.gradle.kts`
* `core/agent/build.gradle.kts` *(new)*
* `core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/**` *(new)*
* `core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/backpressure/**` *(new)*
* `core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/**` *(new)*
* `core/agent/src/commonTest/kotlin/com/example/imagefeed/core/agent/**` *(new)*

## Wiki Impact
None (deferred to Spec `110` once the end-to-end MCP feature lands, or documented incrementally in `109`/`110`).

## Skill Impact
None.

## Acceptance Criteria
- [x] `:core-agent` builds as a pure KMP library depending only on `:core-model`, `kotlinx-coroutines-core`, and `kotlinx-serialization-json`.
- [x] All public APIs in `:core-agent` are non-nullable (`AGENTS.md` Invariant 3).
- [x] `AgentInputValidator` enforces `^[A-Za-z0-9_-]{1,64}$` on IDs and clamps all numeric parameters (`per_page`, `count`, `max_images`, `image_width_px`, `quality`, `limit`, `offset`).
- [x] `BackpressureController` enforces `capacity = 32` queueing, `10s` queue timeout (`TestTimeSource`), segmented `Semaphore` pools (`3`/`2`/`2`), and `15s` `429`/`403` cooldown gating.
- [x] `McpProtocolAdapter` passes `commonTest` suites covering JSON-RPC 2.0 error codes, pre-init gating, `initialize` version negotiation (`2025-06-18` / `2025-03-26`), `tools/list`, `tools/call`, `resources/read`, and `notifications/cancelled` job preemption.
- [x] Zero compiler, `ktlint`, or `detekt` warnings.

## Verification Record
* **Verified**:
  * `./gradlew :core-agent:allTests :core-agent:ktlintCheck :core-agent:detektMetadataCommonMain --console=plain` (18/18 `commonTest` cases passed across `testAndroidHostTest`, `macosArm64Test`, and `iosSimulatorArm64Test`; 0 `:core-agent` compiler, `ktlint`, or `detekt` warnings).
  * `./gradlew :core-agent:compileKotlinIosSimulatorArm64 :core-agent:compileKotlinMacosArm64 :androidApp:assembleDebug ktlintCheck detekt --rerun-tasks --console=plain` (BUILD SUCCESSFUL; pre-existing `LongParameterList` detekt warnings only in unrelated `PhotoDetailsScreen.kt`).
* **Unverified / Gaps**:
  * Real `:shared` `AgentGraph` Metro wiring (deferred to Spec `109`).
  * Real POSIX `stdio` `FrameTransport` & `macosApp`/`iosApp` Xcode integration (deferred to Spec `110`).

## Verification Plan
* **Module Tests**: `./gradlew :core-agent:allTests` (Android host, `iosSimulatorArm64`, `macosArm64`).
* **Cross-Platform Build & Lint**: `./gradlew :core-agent:compileKotlinIosSimulatorArm64 :core-agent:compileKotlinMacosArm64 :androidApp:assembleDebug ktlintCheck detekt`.
