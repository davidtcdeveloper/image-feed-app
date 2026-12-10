# Apple Headless MCP Server Support — Feasibility & Architecture Evaluation

* **Status:** Completed
* **Date:** 2026-12-10
* **Source:** Internal product & architecture feasibility exploration
* **Target Platforms:** iOS Simulator (`17.0+`, `iosApp --mcp` via `xcrun simctl spawn`) & macOS (`14.0+`, `macosApp --mcp` direct CLI), backed by shared Kotlin Multiplatform (`:core-agent`, `:shared`)
* **Scope:** Headless CLI startup bypass in [`iosApp/iosApp/App/iOSApp.swift`](../../../iosApp/iosApp/App/iOSApp.swift), protocol-agnostic capability & backpressure core (`:core-agent`), MCP JSON-RPC 2.0 adapter, lazy Metro `AgentGraph` bindings in `:shared` reusing existing `:feature-*` and `:core-*` repositories, hybrid Base64/`resource_link` image pipeline, iOS Simulator container path resolution in `:core-database`, and `scripts/mcp-server.sh` CLI wrapper.
* **Child Specs:**
  * [`108_core_agent_protocol_and_backpressure.md`](../../archive/108_core_agent_protocol_and_backpressure.md) (Wave 1, `Final`)
  * [`109_shared_agent_graph_handlers_and_image_pipeline.md`](../../archive/109_shared_agent_graph_handlers_and_image_pipeline.md) (Wave 2, `Final`)
  * [`110_apple_mcp_headless_entry_and_stdio_transport.md`](../../archive/110_apple_mcp_headless_entry_and_stdio_transport.md) (Wave 3, `Final`)

---

## 1. Executive Summary & Confirmed Product Decisions

Adding Model Context Protocol (MCP) server capabilities to the Apple targets (`iosApp` and `macosApp`) is **highly feasible** on this codebase with strong code reuse and minimal disruption to the existing SwiftUI/Compose applications. Every core prerequisite already exists in shared Kotlin Multiplatform:

* **Existing Reusable Data & Networking Stack:** All six domain repositories—[`FeedRepository`](../../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/data/FeedRepository.kt), [`SearchRepository`](../../../feature/search/src/commonMain/kotlin/com/example/imagefeed/search/data/SearchRepository.kt), [`PhotoDetailsRepository`](../../../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/PhotoDetailsRepository.kt) (with Spec 98's [`TtlLruCache`](../../../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/TtlLruCache.kt)), [`CollectionsRepository`](../../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/collections/data/CollectionsRepository.kt), [`ProfileRepository`](../../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/profile/data/ProfileRepository.kt), and [`FavoritesRepository`](../../../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/FavoritesRepository.kt)—live cleanly in `:feature-*` and `:core-database` behind compile-time Metro DI ([`Metro.kt`](../../../shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt)).
* **Existing Domain Contracts & Compliance Primitives:** `@Serializable` entities in `:core-model` ([`Photo.kt`](../../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/Photo.kt), [`PhotoCollection.kt`](../../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/PhotoCollection.kt), [`Topic.kt`](../../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/Topic.kt), [`AppError.kt`](../../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/AppError.kt)), `ixid`-preserving CDN sizing (`PhotoUrls.getOptimalUrl`), `BuildKonfig.UNSPLASH_API_KEY` injection ([`HttpClientFactory.kt`](../../../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/HttpClientFactory.kt)), and typed error mapping ([`AppErrorMapper.kt`](../../../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/AppErrorMapper.kt)) require zero reimplementation.
* **Existing Custom Swift Entry Point:** [`AppleAppEntryPoint`](../../../iosApp/iosApp/App/iOSApp.swift#L4-L17) already defines `static func main()`, enabling deterministic `--mcp` argument interception *before* `IOSApp.main()` / `IOSAppModern.main()` boots SwiftUI, `UIApplicationMain` / `NSApplicationMain`, or window scenes.

### Confirmed Product & Architectural Decisions

1. **CLI Launch & Target Scope:** Shared headless `--mcp` `stdio` mode across Apple targets—runnable directly from the command line on macOS (`macosApp.app/Contents/MacOS/macosApp --mcp`) and inside a booted iOS Simulator (`xcrun simctl spawn <udid> <iosApp.app/iosApp> --mcp`), wrapped behind an auto-approvable `./scripts/mcp-server.sh` script (matching [`scripts/ui-snapshot.sh`](../../../scripts/ui-snapshot.sh)).
2. **Image Output Delivery (Hybrid Contract):** Multi-photo query tools return structured metadata + Unsplash attribution + hotlinked URLs / `resource_link` blocks by default, support an opt-in bounded inline Base64 `image` cap (`include_images`, `max_images` clamped `0..3`, resized via `PhotoUrls.getOptimalUrl`), and pair with a dedicated `get_photo_image` tool and `imagefeed://photo/{id}/image` resource returning downsampled Base64 `image` content blocks (`image/jpeg`).
3. **Exposed App Feature Scope:** All 5 stateless Unsplash query domains (Feed/Topics/Random, Unified Search, Photo Details/Stats, Collections, Photographer Profiles/Stats) **plus** read-only local Favorites (`list_favorites`, `get_favorite`) backed by lazy Room KMP initialization.

### Execution Target & Transport Matrix

| Execution Mode | Launch Mechanism | Transport | Local Favorites Access | Primary Use Case |
| :--- | :--- | :--- | :--- | :--- |
| **`macosApp --mcp`** (v1) | Direct POSIX process (`macosApp.app/Contents/MacOS/macosApp --mcp`) | `stdio` (NDJSON-RPC 2.0) | `~/Library/Application Support/com.example.imagefeed.macosApp/favorites.db` | Local desktop AI clients (Claude Desktop, Antigravity, Cursor, CLI agents) |
| **`iosApp --mcp`** (v1) | `xcrun simctl spawn <udid> <iosApp.app/iosApp> --mcp` | `stdio` (NDJSON-RPC 2.0) | App Data container resolved via `IMAGEFEED_DATA_DIR` / `SIMCTL_CHILD_HOME` | Exercising the exact iOS binary and iOS Simulator local favorites store from CLI agents |
| **Future: Streamable HTTP / Physical iOS** | In-app opt-in background server or loopback companion | MCP Streamable HTTP (`POST` + SSE) | Same `AgentGraph` + `FavoritesRepository` | Physical iOS device remote agent control without `simctl` |
| **Future: Android / JVM Headless** | Android `AppFunctions` or JVM CLI runner | Protocol adapter over `:core-agent` | Android Room `FavoritesRepository` | Cross-platform agent parity reusing Layer 1 capabilities |

---

## 2. Architectural & SDK Trade-Off Evaluation (Reuse & Protocol Extensibility)

Per [`AGENTS.md`](../../../AGENTS.md) Core Invariant 1, business logic, networking, and domain orchestration must remain in shared Kotlin (`:core:*`, `:feature:*`, `:shared`), while Apple shells stay thin. Evaluating how to implement the MCP protocol and capability layer yields three main architectural options:

| Option | Approach | Pros | Cons / Risks | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **A. Apple-Only Swift MCP Server** (`modelcontextprotocol/swift-sdk` in `iosApp` over `shared.framework`) | Add SwiftPM `swift-sdk` dependency to `iosApp`/`macosApp` and expose repositories through `MetroHelper` | Official Apple-backed Swift SDK (`StdioTransport` built in); fast Swift compilation | **Violates `AGENTS.md` Invariant 1** (duplicates validation, backpressure, and DTO formatting in Swift); `Kotlin` `@Serializable` models do not bridge to Swift `Codable`; widens `shared.framework` ObjC exports; introduces SwiftPM to a zero-SPM [`iosApp/project.yml`](../../../iosApp/project.yml); zero reuse for Android/`AppFunctions` | **Rejected** |
| **B. Direct Coupling to `io.modelcontextprotocol:kotlin-sdk-server`** | Depend directly on JetBrains/MCP `kotlin-sdk-server` inside `:shared` or feature handlers | Official KMP MCP runtime; handles JSON-RPC framing and schema types | Repo uses bleeding-edge Kotlin `2.4.21`, Coroutines `1.11.0`, Serialization `1.13.0`, and Ktor `3.6.1` ([`gradle/libs.versions.toml`](../../../gradle/libs.versions.toml)), risking native ABI/version conflicts across `iosArm64`, `iosSimulatorArm64`, `macosArm64`, and `android`; coupling capabilities to MCP SDK types inhibits non-MCP protocols | **Rejected as core abstraction** *(optional future adapter)* |
| **C. Three-Layer Hexagonal KMP Agent Architecture** (`:core-agent` + `:shared` `AgentGraph` + Thin Apple POSIX `stdio` Shell) | Isolate protocol-agnostic tools, backpressure, and validation in `:core-agent` alongside a clean `McpProtocolAdapter` over `kotlinx.serialization.json`; assemble lazily in `:shared`; bridge raw POSIX `stdio` in `iosApp` | **Maximum reuse** of existing repositories, `PhotoUrls.getOptimalUrl`, `AppErrorMapper`, and `BuildKonfig`; **zero new third-party dependencies**; protocol-agnostic Layer 1 lets future Streamable HTTP, Android `AppFunctions`, or A2A/tool schemas plug in cleanly; keeps Swift shell under ~150 lines | Requires maintaining ~400–600 lines of spec-compliant JSON-RPC 2.0 / MCP schema serialization in `:core-agent` (well-tested in `commonTest`) | **Selected** |

### Three-Layer Hexagonal Architecture

```mermaid
flowchart LR
    subgraph AppleShell["Layer 3a: Thin Apple Shell (iosApp / macosApp --mcp)"]
        Entry["AppleAppEntryPoint.main()"]
        PosixStdio["PosixStdioTransport (dup/dup2 fd isolation)"]
    end

    subgraph CoreAgent["Layer 1 & 2: :core-agent (Pure KMP + kotlinx-serialization)"]
        TransportPort["FrameTransport (Port)"]
        McpAdapter["McpProtocolAdapter (JSON-RPC 2.0 + MCP 2025-06-18)"]
        FutureAdapter["Future Adapters (Streamable HTTP / AppFunctions)"]
        Dispatcher["AgentDispatcher + BackpressureController"]
        Registry["AgentCapabilityRegistry (Tool/Resource Contracts)"]
    end

    subgraph SharedGraph["Layer 3b: :shared (AgentGraph, Lazy Metro Providers)"]
        Bridge["McpServerBridge (@HiddenFromObjC internals)"]
        Handlers["Feature Capability Handlers + ImageFetchPipeline"]
    end

    subgraph Existing["Existing KMP Modules (Zero Refactor)"]
        Repos[":feature-feed / search / details / collections / profile"]
        Net[":core-network (HttpClient, AppErrorMapper)"]
        Db[":core-database (FavoritesRepository, Room KMP)"]
        Model[":core-model (Photo, PhotoUrls, AppError)"]
    end

    Entry -->|"--mcp"| PosixStdio
    PosixStdio <-->|"NDJSON frames"| TransportPort
    TransportPort <--> McpAdapter
    McpAdapter --> Dispatcher
    FutureAdapter -.-> Dispatcher
    Dispatcher --> Registry
    Registry --> Handlers
    Bridge --> McpAdapter
    Handlers -->|"Lazy Provider<T>"| Repos & Db & Net
    Repos --> Net & Model
    Db --> Model
```

* **Layer 1 — Protocol-Agnostic Capability & Backpressure Core (`:core-agent`):** Uses `imagefeed.kmp.library` + `org.jetbrains.kotlin.plugin.serialization` (no `:core-mvi`, no `:feature-*`, no Room). Defines non-nullable contracts (`AgentToolDefinition`, `AgentResourceTemplate`, `AgentRequest`, `AgentResponse` with sealed `AgentContent` variants: `StructuredText`, `InlineImage`, `ResourceLink`), strict input validators, and `BackpressureController`.
* **Layer 2 — Pluggable Protocol Adapter (`McpProtocolAdapter` inside `:core-agent`):** Implements the MCP JSON-RPC 2.0 lifecycle, capability negotiation, cancellation routing, and schema generation against a minimal `FrameTransport` port (`receiveFrames(): Flow<String>`, `sendFrame(line: String)`). Swapping or adding a Streamable HTTP transport or an alternative agent protocol requires **zero** changes to Layer 1 handlers or backpressure policy.
* **Layer 3 — Headless Assembly & Thin Apple Shell (`:shared` + `iosApp`/`macosApp`):** `:shared` declares an isolated `@SingleIn(AgentScope::class)` `AgentGraph` using lazy `Provider<T>` bindings so capabilities reuse the exact repositories from [`ApplicationGraph`](../../../shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt) without touching `MviViewModel` or `NavigationPreviewCache`. Swift exposes only a minimal `McpServerBridge` entrypoint.

### Kotlin/Native Static Framework Constraint

Unlike [`shared-widget/build.gradle.kts`](../../../shared-widget/build.gradle.kts) (`WidgetShared.framework`, which links exclusively into separate `.appex` widget extension binaries), `--mcp` runs inside the `iosApp` and `macosApp` binaries that already link static `shared.framework` ([`shared/build.gradle.kts`](../../../shared/build.gradle.kts)). Linking a second Kotlin/Native static framework into the same executable causes duplicate Kotlin/Native runtime and Objective-C class symbols. Therefore, `:core-agent` **must** be linked as an `implementation` dependency of `:shared` (just like `:core-network` and `:core-database`), exposing only a tiny Swift-facing `McpServerBridge` while marking all internal protocol and repository symbols `@HiddenFromObjC` to keep `shared.framework` bridging overhead near zero.

---

## 3. Fast Command-Line Startup & Selective Lazy Initialization

To feel instantaneous when invoked by CLI agents (`< 100 ms` from process spawn to `initialize` + `tools/list` readiness), `--mcp` mode must bypass the entire UI runtime and instantiate expensive subsystems strictly on demand.

### Pre-GUI Entry Interception

[`AppleAppEntryPoint.main()`](../../../iosApp/iosApp/App/iOSApp.swift#L4-L17) currently runs before SwiftUI's `App` struct is constructed:

```swift
@main
enum AppleAppEntryPoint {
    static func main() {
        if CommandLine.arguments.contains("--mcp") {
            let exitCode = McpHeadlessRunner.run()
            Foundation.exit(exitCode)
        }
        // Existing macOS / iOS SwiftUI App.main() path
    }
}
```

### Zero-Init Subsystem Audit (`--mcp` Mode)

When `--mcp` is detected, the following GUI and presentation subsystems are **never initialized**:
* `UIApplicationMain` / `NSApplicationMain`, AppKit/UIKit WindowServer registration, and SwiftUI `WindowGroup` scene restoration (`ContentView`, `MacOSContentView`, `DetachedPhotoDetailWindowView`).
* `AppDependencies.live` and `MetroHelper.shared.graph` (`ApplicationGraph`).
* All 8 `MviViewModel` classes, `:core-mvi` `StateFlow`/`Channel` machinery, and `NavigationPreviewCache`.
* `ImageMemoryCache` (50 MB `NSCache` in `KFImage.swift`) and `MapKit` / `MKMapSnapshotter`.

### Three-Tier Lazy DI Graph (`AgentGraph` in `:shared`)

Metro supports injecting `() -> T` / `Provider<T>` for deferred resolution. `AgentGraph` (`@SingleIn(AgentScope::class)`) uses `AgentModule` alongside the existing `@BindingContainer` modules (`AppModule`, `DatabaseModule`, `PhotoDetailsModule`, `FeedModule`, `SearchModule`, `CollectionsModule`, `ProfileModule`) so **no** heavy singletons are built at graph creation time:

1. **Tier 0 — Handshake & Discovery (`initialize`, `notifications/initialized`, `ping`, `tools/list`, `resources/list`, `resources/templates/list`):**
   * Reads purely static tool schemas and resource template metadata compiled into `:core-agent`.
   * **Zero** `HttpClient` instantiation, **zero** `FavoritesDatabase` / SQLite opening, **zero** network I/O.
2. **Tier 1 — Stateless Unsplash Tool Call (e.g., `search_photos`, `get_photo_details`, `get_photo_image`):**
   * Lazily resolves `Provider<HttpClient>` (Darwin `NSURLSession` engine + `BuildKonfig.UNSPLASH_API_KEY`) and the specific `Provider<*Repository>` needed for that tool.
   * `FavoritesDatabase` / `BundledSQLiteDriver` is **never** initialized if the session only runs Unsplash queries.
3. **Tier 2 — Read-Only Favorites Tool / Resource Call (`list_favorites`, `get_favorite`, `imagefeed://favorites`):**
   * Lazily resolves `Provider<FavoritesRepository>` (Room KMP + `BundledSQLiteDriver`).
   * `HttpClient` is **never** allocated if the agent only queries saved favorites.

### iOS Simulator `xcrun simctl spawn` Data-Container Pitfall

Inspection of [`FavoritesDatabase.apple.kt`](../../../core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt#L17-L47) reveals an important path-resolution gap under `xcrun simctl spawn`:

* **macOS (`macosApp --mcp`):** [`iosApp/project.yml`](../../../iosApp/project.yml) leaves `ENABLE_APP_SANDBOX` unset/disabled on `macosApp`, and `NSBundle.mainBundle.bundleIdentifier` is `com.example.imagefeed.macosApp`. `NSApplicationSupportDirectory` resolves directly to `~/Library/Application Support/com.example.imagefeed.macosApp/favorites.db`, sharing the exact database used by the macOS GUI app.
* **iOS Simulator (`xcrun simctl spawn <udid> <iosApp.app/iosApp> --mcp`):** `NSBundle.mainBundle.bundleIdentifier` resolves to `com.example.imagefeed.iosApp` from `iosApp.app/Info.plist`, **but** `simctl spawn` defaults `HOME` to the Simulator device's root container rather than the installed app's sandboxed Data container (`xcrun simctl get_app_container <udid> com.example.imagefeed.iosApp data`). Without container alignment, `list_favorites` on iOS Simulator would open an empty database at the wrong path.
* **Recommended Fix:**
  1. Add an optional environment override in `appleDatabasePath(bundleId: String)` inside [`FavoritesDatabase.apple.kt`](../../../core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt) checking `NSProcessInfo.processInfo.environment["IMAGEFEED_DATA_DIR"]` (if non-blank, store `favorites.db` under `<IMAGEFEED_DATA_DIR>/Library/Application Support/<bundleId>/`).
  2. Have `scripts/mcp-server.sh ios-sim` automatically resolve the app's Data container via `xcrun simctl get_app_container` and export `SIMCTL_CHILD_IMAGEFEED_DATA_DIR` (falling back gracefully if the app has not yet launched).
  3. Because Room + `BundledSQLiteDriver` enables SQLite WAL mode by default, read-only MCP queries (`list_favorites`, `get_favorite`) can safely run concurrently even if the GUI app is open in the Simulator or on macOS.

---

## 4. Multi-Stage Backpressure, Concurrency & Rate-Limit Protection

AI agents frequently issue bursts of parallel `tools/call` requests (e.g., fanning out 10 `get_photo_image` or `search_photos` calls in one turn). Without layered backpressure, parallel requests would exhaust Unsplash's 50 req/hr demo quota, spike Darwin `URLSession` sockets and memory with decoded Base64 image buffers, or interleave frames on `stdout`.

Layer 1 (`BackpressureController` in `:core-agent`) enforces five coordinated safeguards:

1. **Bounded Inbound Request Queue (`capacity = 32`) & Queue Timeout (`10s`):**
   * The JSON-RPC dispatch loop reads from `FrameTransport` into a bounded `Channel` (`capacity = 32`, `SUSPEND` overflow). When 32 tool requests are already queued/running, the reader naturally suspends reading `stdin`, exerting OS pipe backpressure on the parent agent process.
   * Each queued request tracks its enqueue mark (`TimeSource.Monotonic`); if it waits longer than `10.seconds` before acquiring execution capacity, it fails cleanly with `CallToolResult(isError = true)` explaining the overload/retry window rather than timing out the entire MCP session.
2. **Segmented In-Flight `Semaphore` Pools vs. `CoroutineDispatcher.limitedParallelism`:**
   * **Unsplash Metadata API (`Semaphore(permits = 3)`):** Caps concurrent in-flight Ktor JSON API calls across Feed/Search/Details/Collections/Profile so bursts remain orderly without tripping HTTP connection storms.
   * **Ephemeral Image Fetch (`Semaphore(permits = 2)`):** Separately bounds heavy binary image downloads so at most 2 raw image buffers live in memory simultaneously (bounding transient image heap to ~4–8 MB total).
   * **Local Favorites Reads (`Semaphore(permits = 2)`):** Keeps local SQLite reads fast and independent of network saturation.
   * **Why `CoroutineDispatcher.limitedParallelism(N)` Cannot Replace `Semaphore(N)` for Suspending I/O:** `limitedParallelism(N)` only bounds how many threads execute runnable coroutine continuations at the same CPU instant—it does **not** hold a slot across suspension points. In `ktor-client-darwin`, Ktor dispatches each request onto Apple's asynchronous `NSURLSessionDataTask.resume()` and immediately suspends, freeing the dispatcher slot in microseconds so all 32 queued requests still launch concurrently onto the network (and multiplex over HTTP/2). Likewise, [`RoomFavoritesRepository`](../../../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/RoomFavoritesRepository.kt) internally switches to Room's `Dispatchers.IO` ([`FavoritesDatabase.apple.kt`](../../../core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt)) and `withContext(Dispatchers.Default)`, bypassing any caller-side `limitedParallelism` wrapper. `Semaphore.withPermit` holds the permit across the entire suspending I/O boundary while preserving structured `withTimeout` and `notifications/cancelled` propagation cleanly (unlike an `N`-worker `Channel` pool requiring command closures and `CompletableDeferred` hops).
   * **Where `limitedParallelism` *Is* Used Instead of `Mutex` / Locks:**
     * `Dispatchers.Default.limitedParallelism(1)` serializes non-suspending state maps (active `RequestId -> Job` tracking, in-flight `(photoId, widthPx, quality) -> Deferred` image coalescing, and `429`/`403` cooldown timestamps), matching the existing [`TtlLruCache`](../../../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/TtlLruCache.kt) pattern.
     * `Dispatchers.Default.limitedParallelism(2)` bounds synchronous CPU-bound Base64 encoding off main/I/O threads.
3. **Fan-Out Clamping, In-Flight Coalescing & TTL Cache Reuse:**
   * All list/query parameters enforce hard ceilings: `per_page` (`1..20`, default `10`), `get_random_photos.count` (`1..10`, default `1`), inline `max_images` (`0..3`, default `0`), `image_width_px` (`64..1024`, default `512`), and `quality` (`10..85`, default `75`).
   * Concurrent identical image fetches keyed by `(photoId, widthPx, quality)` share a single in-flight `Deferred` inside `ImageFetchPipeline` (confined via `Dispatchers.Default.limitedParallelism(1)`) so duplicate tool calls never download the same CDN asset twice.
   * `get_photo_details` automatically benefits from Spec 98's [`TtlLruCache`](../../../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/TtlLruCache.kt) inside `PhotoDetailsRepositoryImpl`.
4. **Serialized `stdout` Writer & POSIX File-Descriptor Isolation (`dup` / `dup2`):**
   * Any stray `print()`, `NSLog`, Ktor log, or SQLite diagnostic written to fd `1` (`stdout`) corrupts NDJSON-RPC framing.
   * At `--mcp` startup in `PosixStdioTransport`, immediately duplicate `STDOUT_FILENO` (`let protocolFd = dup(STDOUT_FILENO)`) and redirect fd `1` to stderr (`dup2(STDERR_FILENO, STDOUT_FILENO)`).
   * All outbound protocol frames serialize through `Dispatchers.IO.limitedParallelism(1)` writing synchronously to `protocolFd` with explicit `fflush`, guaranteeing FIFO atomic newline-delimited JSON frames without a separate writer actor channel or `Mutex`.
5. **MCP `notifications/cancelled` Preemption & Upstream `429`/`403` Cooldown:**
   * `McpProtocolAdapter` tracks active `RequestId -> Job` entries on `Dispatchers.Default.limitedParallelism(1)`. Receiving MCP `notifications/cancelled` immediately cancels the corresponding coroutine `Job`, aborting in-flight Ktor I/O and releasing `Semaphore` permits.
   * When Unsplash returns HTTP `429` or `403` rate-limit errors (`AppError.Server(429)` / `AppError.Server(403)`), `BackpressureController` opens a short monotonic cooldown gate (`15.seconds`, or honoring `Retry-After` if present) so queued requests fail fast with a structured rate-limit message rather than burning remaining quota.

---

## 5. MCP Specification Adherence, Capability Surface & Hybrid Image Pipeline

### 5.1 MCP Protocol & Lifecycle Compliance

`McpProtocolAdapter` implements the **Model Context Protocol** JSON-RPC 2.0 wire contract:

* **Transport Framing:** Newline-delimited UTF-8 JSON-RPC 2.0 messages (`\n` terminated, no embedded unescaped newlines) over `stdio`.
* **Initialization & Version Negotiation:** Responds to `initialize` with `protocolVersion` `"2025-06-18"` (negotiating `"2025-03-26"` cleanly when requested by older clients), `serverInfo` (`name = "imagefeed-mcp"`, `version`), and declared `capabilities`: `tools` (`listChanged: false`), `resources` (`subscribe: false`, `listChanged: false`), and `logging`. Enforces strict pre-initialization gating (rejecting operational methods before `initialize` completes, while allowing `ping`).
* **Standard Lifecycle & Utility Methods:** `initialize`, `notifications/initialized`, `ping`, `tools/list`, `tools/call`, `resources/list`, `resources/templates/list`, `resources/read`, `notifications/cancelled`, and `logging/setLevel` (emitting structured logs strictly via `stderr` or MCP `notifications/message` over `protocolFd`, never raw `stdout`).
* **Error Separation:** Protocol/schema errors (`-32700` Parse error, `-32600` Invalid Request, `-32601` Method not found, `-32602` Invalid params) return JSON-RPC `error` objects; domain/network/Unsplash failures map [`AppError`](../../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/AppError.kt) (`Network`, `Timeout`, `NotFound`, `Server(code)`, `Unknown`) into `CallToolResult(isError = true, content = [TextContent(...)])` so the LLM can reason and recover.
* **Tool Annotations & Validation:** Every v1 tool sets MCP tool annotations `readOnlyHint = true`, `destructiveHint = false`, and `idempotentHint = true`. All IDs (`photo_id`, `collection_id`) enforce the project's existing regex `^[A-Za-z0-9_-]{1,64}$` (matching [`DeepLinkParserTests.swift`](../../../iosApp/iosAppTests/DeepLinkParserTests.swift)), preventing path-segment injection into Ktor URLs.

### 5.2 V1 Tool & Resource Catalog

| Domain | MCP Tool / Resource | Underlying Repository / API | Key Inputs (Clamped) | Default Output & Image Behavior |
| :--- | :--- | :--- | :--- | :--- |
| **Feed & Topics** | `get_editorial_feed` | [`FeedRepository.getPhotos`](../../../feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/data/FeedRepository.kt#L7-L10) | `page` (`>= 1`), `per_page` (`1..20`), `include_images` (`false`), `max_images` (`0..3`), `image_width_px` (`64..1024`) | JSON photo summaries + `resource_link` (`imagefeed://photo/{id}/image`) + optional `<= 3` Base64 thumbnails |
| **Feed & Topics** | `list_topics` | `FeedRepository.getTopics` | `page` (`>= 1`), `per_page` (`1..20`) | JSON topic slugs, titles, descriptions, photo counts |
| **Feed & Topics** | `get_topic_photos` | `FeedRepository.getTopicPhotos` | `topic_slug`, `page`, `per_page`, `include_images`, `max_images`, `image_width_px` | JSON photo summaries + `resource_link` + optional `<= 3` Base64 thumbnails |
| **Feed & Topics** | `get_random_photos` | `FeedRepository.getRandomPhotos` | `query`, `orientation`, `count` (`1..10`, default `1`), `include_images`, `max_images`, `image_width_px` | JSON photo summaries + `resource_link` + optional `<= 3` Base64 thumbnails |
| **Search** | `search_photos` | [`SearchRepository.searchPhotos`](../../../feature/search/src/commonMain/kotlin/com/example/imagefeed/search/data/SearchRepository.kt#L9-L17) | `query`, `page`, `per_page`, `order_by`, `color`, `orientation`, `content_filter`, `include_images`, `max_images`, `image_width_px` | Paginated JSON results (`total`, `total_pages`, `results`) + `resource_link` + optional `<= 3` Base64 thumbnails |
| **Search** | `search_collections` | `SearchRepository.searchCollections` | `query`, `page`, `per_page` | Paginated JSON collection summaries + photographer attribution |
| **Search** | `search_users` | `SearchRepository.searchUsers` | `query`, `page`, `per_page` | Paginated JSON user summaries + profile links |
| **Details & Images** | `get_photo_details` | [`PhotoDetailsRepository`](../../../feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/PhotoDetailsRepository.kt) (`getPhotoDetails` + `getPhotoStats`) | `photo_id`, `force_refresh` (`false`), `include_image` (`false`), `image_width_px` (`512`) | Concurrent details + EXIF + location + tags + stats + attribution + optional single Base64 image |
| **Details & Images** | `get_photo_image` | `PhotoDetailsRepository.getPhotoDetails` + `ImageFetchPipeline` | `photo_id`, `width_px` (`64..1024`, default `512`), `quality` (`10..85`, default `75`) | **Primary image output tool:** Base64 `image` content block (`image/jpeg`) + mandatory photographer attribution & Unsplash referral text block |
| **Collections** | `list_collections` | [`CollectionsRepository.getCollections`](../../../feature/collections/src/commonMain/kotlin/com/example/imagefeed/collections/data/CollectionsRepository.kt#L7-L10) | `page`, `per_page` | JSON collection metadata + preview URLs |
| **Collections** | `get_collection_details` | `CollectionsRepository.getCollection` + `getRelatedCollections` | `collection_id`, `include_related` (`false`) | JSON collection details + optional related collections |
| **Collections** | `get_collection_photos` | `CollectionsRepository.getCollectionPhotos` | `collection_id`, `page`, `per_page`, `include_images`, `max_images`, `image_width_px` | JSON photo summaries + `resource_link` + optional `<= 3` Base64 thumbnails |
| **Profiles** | `get_user_profile` | [`ProfileRepository`](../../../feature/profile/src/commonMain/kotlin/com/example/imagefeed/profile/data/ProfileRepository.kt) (`getUserProfile` + `getUserStats`) | `username`, `include_stats` (`true`) | JSON photographer bio, social links, and stats |
| **Profiles** | `get_user_photos` | `ProfileRepository.getUserPhotos` | `username`, `page`, `per_page`, `include_images`, `max_images`, `image_width_px` | JSON photo summaries + `resource_link` + optional `<= 3` Base64 thumbnails |
| **Profiles** | `get_user_collections` | `ProfileRepository.getUserCollections` | `username`, `page`, `per_page` | JSON user collections |
| **Favorites (RO)** | `list_favorites` | [`FavoritesRepository.observeFavoritePhotos`](../../../core/database/src/commonMain/kotlin/com/example/imagefeed/core/database/FavoritesRepository.kt#L9) (`.first()`) | `limit` (`1..50`, default `20`), `offset` (`>= 0`) | JSON locally bookmarked photos (lazy Room init) |
| **Favorites (RO)** | `get_favorite` | `FavoritesRepository.getFavoriteById` | `photo_id` | JSON single bookmarked photo or `NotFound` tool error |
| **Resources** | `imagefeed://favorites`, `imagefeed://topics`, `imagefeed://photo/{id}`, `imagefeed://photo/{id}/image`, `imagefeed://collection/{id}`, `imagefeed://user/{username}` | Same lazy `Provider<*Repository>` handlers | URI template path variables (`photo_id`, `collection_id`, `username`) | JSON `text` resources (`application/json`) or `blob` Base64 image resource (`image/jpeg`) |

### 5.3 Hybrid Image Pipeline & Unsplash API Compliance

* **CDN Fetch Strategy:** Rather than downloading raw multi-megabyte Unsplash originals into Swift for `CGImageSource` resizing (like [`WidgetImageLoader.swift`](../../../iosApp/WidgetExtension/WidgetImageLoader.swift)), `ImageFetchPipeline` in `:shared` constructs a CDN-resized JPEG URL via `PhotoUrls.getOptimalUrl(targetWidthPx = widthPx, quality = quality)` with `&fm=jpg` (preserving `ixid`), fetches bytes into an ephemeral in-memory `ByteArray` via a dedicated unauthenticated/CDN Ktor client (using `HttpClient` without attaching Unsplash `Client-ID` headers to `images.unsplash.com`), verifies `Content-Type` (`image/*`) and max payload size (`<= 2 MB`), and encodes with `kotlin.io.encoding.Base64`. Because Unsplash's Imgix CDN honors `w=`, `q=`, and `fm=jpg` server-side, payloads stay small (~40–150 KB for `512 px` at `q=75`) and 100% cross-platform in Kotlin.
* **Strict Non-Compliance Guards ([`wiki/business-rules.md`](../../../wiki/business-rules.md)):**
  1. **Zero Disk Image Caching:** Image bytes live strictly in ephemeral memory for the duration of the MCP tool response and are never written to temp files or disk caches.
  2. **`ixid` & Attribution Mandate:** Every tool result (including `get_photo_image` and inline image lists) includes photographer `user.name`, `user.username`, and referral URL (`?utm_source=ImageFeedApp&utm_medium=referral`), with `ixid` untouched on all photo URLs.
  3. **No Automatic Download Tracking:** `PhotoDownloadTracker.trackDownload` must **never** be called when AI agents query photos or fetch `image` content blocks (mirroring widget rules in `wiki/business-rules.md`).

---

## 6. Proposed Wave-Ordered Child Specification Decomposition (Preview)

Upon user approval (`Accepted`), this research will decompose cleanly into **three sequential/parallelizable specs** via [`spec-author`](../../../.agents/skills/spec-author/SKILL.md) with explicit `Disjoint Ownership`:

| Wave | Planned Spec | Scope & Ownership | Verification Target |
| :---: | :--- | :--- | :--- |
| **Wave 1** | **Spec A: Protocol-Agnostic Agent Core, Backpressure Engine & MCP JSON-RPC Router (`:core-agent`)** | `settings.gradle.kts`, `core/agent/**` (non-nullable `AgentToolDefinition`, `AgentResponse`, `BackpressureController`, `FrameTransport`, `McpProtocolAdapter`, ID validator, `commonTest` suite) | `./gradlew :core-agent:allTests :core-agent:ktlintCheck :core-agent:detekt` |
| **Wave 2** *(Depends on Wave 1)* | **Spec B: Shared Headless `AgentGraph`, Feature Capability Handlers & Image Pipeline (`:shared`, `:core-database`)** | `shared/build.gradle.kts`, `shared/src/commonMain/kotlin/com/example/imagefeed/agent/**` (Metro `AgentGraph` with lazy `Provider<T>`, all 17 tools + 6 resources, `ImageFetchPipeline`, `McpServerBridge`), `core/database/src/appleMain/.../FavoritesDatabase.apple.kt` (`IMAGEFEED_DATA_DIR`), `commonTest` + `macosArm64Test` with `ktor-client-mock` & fakes | `./gradlew :shared:allTests :androidApp:assembleDebug ktlintCheck detekt` |
| **Wave 3** *(Depends on Wave 2)* | **Spec C: Apple `--mcp` Headless Entry Point, POSIX `stdio` Transport & `scripts/mcp-server.sh` (`iosApp`, `macosApp`, `scripts/`)** | `iosApp/iosApp/App/iOSApp.swift`, `iosApp/iosApp/MCP/**` (`McpHeadlessRunner`, `PosixStdioTransport` with `dup`/`dup2`), `iosApp/iosAppTests/McpHeadlessTests.swift`, `scripts/mcp-server.sh`, `wiki/` updates | `xcodegen`, `iosApp` + `macosApp` builds & tests, end-to-end CLI smoke tests on `macosApp --mcp` & `xcrun simctl spawn` `iosApp --mcp` |

---

## 7. Risks, Watch-Outs & Verification Targets

1. **Cold-Start Handshake & Zero-GUI Guarantee:** Verify in unit/smoke tests that launching `macosApp --mcp` and `xcrun simctl spawn <udid> <iosApp> --mcp` completes `initialize` -> `tools/list` without instantiating `ApplicationGraph`, `FavoritesDatabase`, `HttpClient`, or SwiftUI views, and exits `0` cleanly on `stdin` EOF.
2. **Stdio Pipe Deadlocks & Log Leakage:** Validate via integration tests that `println` / `NSLog` calls inside `--mcp` mode route exclusively to `stderr` via `dup2(STDERR_FILENO, STDOUT_FILENO)`, keeping `stdout` strictly valid NDJSON-RPC 2.0 frames even under concurrent `get_photo_image` bursts.
3. **LLM Context & Memory Caps:** Enforce hard caps (`max_images <= 3`, `width_px <= 1024`, raw payload `<= 2 MB`, `maxImageConcurrency = 2`) so parallel image calls neither OOM iOS Simulator processes nor blow up agent context windows.
4. **Cross-Platform Build Policy ([`AGENTS.md`](../../../AGENTS.md)):** Because `:core-agent`, `:core-database`, and `:shared` are shared KMP modules, every implementation wave must pass Android (`:androidApp:assembleDebug`), Kotlin/Native (`iosSimulatorArm64` + `macosArm64`), `iosApp`, and `macosApp` Xcode builds with zero warnings.
5. **macOS Code Signing / Simulator App Discovery:** `scripts/mcp-server.sh` should resolve built `macosApp.app` and booted iOS Simulator `iosApp.app` binaries from standard DerivedData or explicit `--binary` / `--udid` arguments without requiring Xcode GUI to remain open.
