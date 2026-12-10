# 109 — Shared Headless `AgentGraph`, Feature Capability Handlers & Image Pipeline (`:shared`, `:core-database`)

* **Status:** Implemented (Final)
* **Parent Research:** [`apple_mcp_server_support.md`](../researches/apple_mcp_server_support.md)
* **Wave:** 2
* **Depends On:** `108`
* **Disjoint Ownership:** `shared/build.gradle.kts`, `shared/src/commonMain/kotlin/com/example/imagefeed/agent/**` *(new)*, `shared/src/commonTest/kotlin/com/example/imagefeed/agent/**` *(new)*, `core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt`, `core/database/src/appleTest/**` *(if added)*

## Overview / Problem
With `:core-agent` providing the protocol-agnostic capability core and MCP JSON-RPC adapter, `:shared` must assemble an isolated, lazily initialized Metro `AgentGraph` that wires all 17 read-only MCP tools and 6 resource templates to existing `:feature-*` and `:core-database` repositories without booting `ApplicationGraph`, `MviViewModel`, or `NavigationPreviewCache`. In addition, `:core-database` on Apple needs an `IMAGEFEED_DATA_DIR` override so `xcrun simctl spawn` iOS Simulator invocations access the installed app's sandboxed `favorites.db` rather than the Simulator's root `HOME`.

## Options Evaluated
| Option | Approach | Verdict | Rationale |
| :--- | :--- | :---: | :--- |
| **A. Reuse `ApplicationGraph` eagerly** | Resolve `MetroHelper.shared.graph` in `--mcp` mode | Rejected | Eagerly instantiates `NavigationPreviewCache` and couples headless CLI startup to GUI graph wiring. |
| **B. Separate `AgentShared.framework`** | Build a second static K/N framework for MCP | Rejected | Linking two Kotlin/Native static frameworks into `iosApp`/`macosApp` causes duplicate K/N runtime and ObjC class symbols. |
| **C. Lazy `AgentGraph` inside `:shared` + `@HiddenFromObjC` internals** | Link `:core-agent` as `implementation` in `:shared` with `Provider<T>` bindings and minimal `McpServerBridge` | **Selected** | Zero duplicate K/N runtime; Tier 0 handshake creates zero `HttpClient`/SQLite instances; minimal ObjC export surface. |

## Architecture / Workstreams
1. **iOS Simulator Container Path Fix (`:core-database`)**:
   * Update `appleDatabasePath(bundleId: String)` in `core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt` to check `NSProcessInfo.processInfo.environment["IMAGEFEED_DATA_DIR"]`.
   * When non-blank, resolve `favorites.db` under `<IMAGEFEED_DATA_DIR>/Library/Application Support/<bundleId>/favorites.db` (creating intermediate directories as needed) so `xcrun simctl spawn` shares the exact Room database with the installed `iosApp` without altering `FavoritesDatabase` schema (`version = 1`).
2. **Isolated Lazy Metro `AgentGraph` (`:shared`)**:
   * Add `implementation(project(":core-agent"))` to `shared/build.gradle.kts` (never `export(...)`, keeping `:core-agent` internal to `shared.framework`).
   * Define `@Scope @HiddenFromObjC annotation class AgentScope`, `@BindingContainer internal object AgentModule`, and `@SingleIn(AgentScope::class) @DependencyGraph(scope = AgentScope::class, bindingContainers = [AgentModule::class, AppModule::class, DatabaseModule::class, PhotoDetailsModule::class, FeedModule::class, SearchModule::class, CollectionsModule::class, ProfileModule::class]) internal interface AgentGraph`.
   * Inject all heavy dependencies (`HttpClient`, `FeedRepository`, `SearchRepository`, `PhotoDetailsRepository`, `CollectionsRepository`, `ProfileRepository`, `FavoritesRepository`) via Metro `() -> T` / `Provider<T>` so:
     * **Tier 0** (`initialize`, `tools/list`, `resources/list`, `resources/templates/list`) allocates zero `HttpClient` and zero `FavoritesDatabase`.
     * **Tier 1** (Unsplash tools) never opens `FavoritesDatabase`.
     * **Tier 2** (Favorites tools/resources) never allocates `HttpClient`.
3. **17 Tools + 6 Resources Capability Handlers (`:shared`)**:
   * Implement handlers for all 5 Unsplash domains + read-only Favorites per Section 5.2 of `apple_mcp_server_support.md`:
     * Feed & Topics: `get_editorial_feed`, `list_topics`, `get_topic_photos`, `get_random_photos`.
     * Search: `search_photos`, `search_collections`, `search_users`.
     * Details & Images: `get_photo_details` (concurrent `getPhotoDetails` + `getPhotoStats` benefiting from Spec 98 `TtlLruCache`), `get_photo_image`.
     * Collections: `list_collections`, `get_collection_details`, `get_collection_photos`.
     * Profiles: `get_user_profile`, `get_user_photos`, `get_user_collections`.
     * Favorites (RO): `list_favorites`, `get_favorite`.
     * Resources: `imagefeed://favorites`, `imagefeed://topics`, `imagefeed://photo/{id}`, `imagefeed://photo/{id}/image`, `imagefeed://collection/{id}`, `imagefeed://user/{username}`.
   * Map repository `Throwable` failures via `AppErrorMapper` into `AgentResponse` tool errors without crashing the server loop.
4. **Ephemeral `ImageFetchPipeline` & Unsplash Compliance (`:shared`)**:
   * Build CDN-resized JPEG URLs using `PhotoUrls.getOptimalUrl(targetWidthPx = widthPx, quality = quality)` with `&fm=jpg` (preserving `ixid`).
   * Fetch bytes into memory using a dedicated unauthenticated Ktor `HttpClient` (no `Client-ID` header sent to `images.unsplash.com`), validate `Content-Type` (`image/*`) and max size (`<= 2 MB`), coalesce concurrent identical `(photoId, widthPx, quality)` requests via a `Deferred` map confined to `Dispatchers.Default.limitedParallelism(1)`, and encode Base64 on `Dispatchers.Default.limitedParallelism(2)`.
   * **Compliance:** Zero disk image caching; mandatory photographer `user.name`, `user.username`, and `?utm_source=ImageFeedApp&utm_medium=referral` attribution on every photo/image result; **never** call `PhotoDownloadTracker.trackDownload`.
5. **Minimal Swift-Facing `McpServerBridge` (`:shared`)**:
   * Expose a single thin non-nullable `McpServerBridge` class/object for Swift (`iosApp`), taking a frame-reading/writing bridge or `McpTransportBridge` interface, and mark all internal `:shared` agent classes `@HiddenFromObjC`.

## Target Files
* `shared/build.gradle.kts`
* `shared/src/commonMain/kotlin/com/example/imagefeed/agent/**` *(new: `AgentMetro.kt`, `AgentHandlers.kt`, `ImageFetchPipeline.kt`, `McpServerBridge.kt`)*
* `shared/src/commonTest/kotlin/com/example/imagefeed/agent/**` *(new: `AgentGraphLazyInitTest.kt`, `AgentHandlersTest.kt`, `ImageFetchPipelineTest.kt` using `ktor-client-mock` & fakes)*
* `core/database/src/appleMain/kotlin/com/example/imagefeed/core/database/FavoritesDatabase.apple.kt`
* `core/database/src/appleTest/kotlin/com/example/imagefeed/core/database/AppleDatabasePathTest.kt` *(new, if testable without bundle)*

## Wiki Impact
None (consolidated into Spec `110` wiki sync).

## Skill Impact
None.

## Acceptance Criteria
- [x] `AgentGraph` initializes Tier 0 (`initialize`, `tools/list`, `resources/list`) without instantiating `HttpClient` or `FavoritesDatabase`.
- [x] All 17 MCP tools and 6 resource templates are registered, validated, and tested in `commonTest` using fake repositories / `MockEngine`.
- [x] `ImageFetchPipeline` preserves `ixid`, enforces `<= 2 MB` and `image/*` validation, coalesces concurrent identical image fetches, never caches to disk, and never invokes `PhotoDownloadTracker`.
- [x] `FavoritesDatabase.apple.kt` honors `IMAGEFEED_DATA_DIR` when non-blank and falls back to `NSApplicationSupportDirectory` otherwise.
- [x] `McpServerBridge` exposes a clean, non-nullable Swift-facing surface with internal types marked `@HiddenFromObjC`.
- [x] Zero compiler, `ktlint`, or `detekt` warnings across Android, `iosSimulatorArm64`, and `macosArm64`.

## Verification Record
* **Verified**:
  * `./gradlew :shared:ktlintFormat :core-database:allTests :shared:allTests :androidApp:assembleDebug ktlintCheck :shared:detektMetadataCommonMain --console=plain` (`BUILD SUCCESSFUL`; Android host, `iosSimulatorArm64`, and `macosArm64` tests all passed; 0 `ktlintCheck` or `:shared:detektMetadataCommonMain` warnings).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO` (`** BUILD SUCCEEDED **`).
  * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO` (`** BUILD SUCCEEDED **`).
* **Unverified / Gaps**:
  * End-to-end Apple `--mcp` CLI entry point, POSIX `stdio` transport, and `scripts/mcp-server.sh` integration (deferred to Spec `110`).

## Verification Plan
* **Shared & Apple K/N Tests**: `./gradlew :core-database:allTests :shared:allTests` (including `macosArm64Test` and `iosSimulatorArm64Test`).
* **Platform Builds & Lint**: `./gradlew :androidApp:assembleDebug ktlintCheck detekt` + `xcodebuild` for `iosApp` and `macosApp` to verify `shared.framework` exports cleanly with zero Swift regressions.
