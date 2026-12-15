# 118 — MCP Shared Handlers, Image Pipeline & Modularization Hardening

* **Status:** Implemented (Final)
* **Related Archived Research:** [`apple_mcp_server_support.md`](../researches/archive/apple_mcp_server_support.md) *(Follow-up to Spec [`109`](109_shared_agent_graph_handlers_and_image_pipeline.md))*
* **Wave:** 2 *(parallel with `119`)*
* **Depends On:** `115`
* **Disjoint Ownership:** `shared/src/commonMain/kotlin/com/example/imagefeed/agent/**` *(excluding `McpServerBridge.kt`)*, `shared/src/commonTest/kotlin/com/example/imagefeed/agent/**`, `core/model/src/commonMain/kotlin/com/example/imagefeed/model/Photo.kt`, `core/database/src/appleTest/kotlin/com/example/imagefeed/core/database/AppleDatabasePathTest.kt`

## Overview / Problem
Review of Spec `109` (`AgentHandlers`, `ImageFetchPipeline`, `AgentMetro`, and tests) uncovered cross-pool concurrency leaks, unbounded memory/socket edge cases, Unsplash compliance gaps, weak error fidelity, Swift Export symbol leaks, and test issues:
1. **Cross-pool concurrency leaks:** Inline images in `get_photo_details` and `appendInlineImages` run under `METADATA` without acquiring `IMAGE_FETCH` permits (allowing up to 5 concurrent image downloads while swallowing `ImageFetchResult.Failure` and CDN `429`/`403` cooldown triggers). Conversely, `get_photo_image` and `imagefeed://photo/{id}/image` call `photoDetailsRepository().getPhotoDetails(photoId)` under `IMAGE_FETCH` instead of `METADATA`, and 5 handlers fan out 2 concurrent Unsplash JSON calls under 1 permit (allowing up to 8 concurrent API calls instead of 3).
2. **`ImageFetchPipeline` & `AgentMetro` gaps:** Chunked CDN responses without `Content-Length` call `response.readRawBytes()` before checking `MAX_IMAGE_BYTES`; detached `fetchScope` ignores caller cancellation and never shuts down; `@CdnHttpClient` omits `HttpTimeout` and is never closed; `auto=format` (`Photo.kt`) conflicts with `&fm=jpg` (`ImageFetchPipeline.kt`); and `ImageFetchResult` leaks publicly into `Shared` Swift Export.
3. **Monolith, Unsplash compliance, schemas & error mapping:** `AgentHandlers.kt` is 1,136 lines suppressing 4 Detekt rules; `userSummaryJson` omits `portfolioUrl` and `social`; `encodeSearchCollectionsJson`, `encodeTopicsJson`, and `collectionJson` miss UTM referral HTML URLs; `imagefeed://photo/{id}/image` omits companion photographer attribution; search/random schemas lack `"enum"`/`"minimum"`/`"maximum"`/`"default"` constraints; `get_photo_image` and `imagefeed://photo/{id}/image` discard `fetched.message`; Favorites errors map to `AppError.Network`; optional stats failures fail whole calls; `get_random_photos` sets `idempotentHint = true`; and `encodeUserProfileJson(user: User, stats: UserStats?)` has a nullable parameter (`AGENTS.md` Invariant 3).
4. **Tests:** `ImageFetchPipelineTest` races `TestDispatcher` against `Dispatchers.Default`, `AgentGraphLazyInitTest` never tests the real `AgentGraph`, and `AppleDatabasePathTest` pollutes `~/Library/Application Support/com.example.imagefeed`.

## Options Evaluated
| Area | Option A | Option B | Verdict |
| :--- | :--- | :--- | :---: |
| **`AgentHandlers` Structure** | Split into cohesive per-domain handler builders + shared serializer/schema helpers (0 Detekt suppressions) | Keep single 1,136-line file with suppressions | **Option A** |
| **Dual-Request Fan-Out Metering** | Acquire `METADATA` permits per upstream Unsplash call (or sequence optional secondary stats under metered permit) | Allow 2 concurrent HTTP calls per 1 permit | **Option A** |

## Architecture / Workstreams
1. **Cross-Pool Concurrency & Inline Image Discipline (`AgentHandlers` + `BackpressureController` integration)**:
   * Route inline image fetches (`get_photo_details`, `appendInlineImages`) through `BackpressurePool.IMAGE_FETCH`, propagate CDN `429`/`403` cooldown signals, and surface/annotate partial inline image failures instead of silently dropping them.
   * Execute `photoDetailsRepository().getPhotoDetails(photoId)` inside `get_photo_image` and `imagefeed://photo/{id}/image` under `METADATA` before acquiring `IMAGE_FETCH`.
   * Ensure dual-request handlers (`get_photo_details`, `get_collection_details` with `include_related`, `get_user_profile`, `imagefeed://photo/{id}`, `imagefeed://user/{username}`) meter every Unsplash API call against `METADATA` (`3` permits max).
2. **`ImageFetchPipeline` & `AgentMetro` Hardening**:
   * Stream CDN responses via `bodyAsChannel()` with a hard `MAX_IMAGE_BYTES + 1` cap so chunked responses cannot cause OOM spikes.
   * Replace detached `fetchScope` with reference-counted coalescing cancellation and an explicit close/shutdown lifecycle that also closes `@CdnHttpClient`.
   * Install `HttpTimeout` on `@CdnHttpClient` in `AgentMetro.kt`.
   * Strip existing `auto=` and `fm=` query parameters in `Photo.kt` / `ImageFetchPipeline.kt` before forcing `fm=jpg`.
   * Mark `ImageFetchResult`, `AgentScope`, and `CdnHttpClient` `internal` so `ImageFetchResult` does not leak into `Shared` Swift Export.
3. **Domain Modularization, Unsplash Compliance, Schemas & Error Fidelity**:
   * Split `AgentHandlers.kt` by domain (`FeedAgentHandlers`, `SearchAgentHandlers`, `DetailsAgentHandlers`, `CollectionsAgentHandlers`, `ProfileAgentHandlers`, `FavoritesAgentHandlers`, `AgentJsonSerializer`, `AgentSchemaBuilder`) and eliminate all 4 `@Suppress` annotations.
   * Include `user.portfolioUrl` and `user.social` in `userSummaryJson`.
   * Include UTM-tagged HTML referral links (`?utm_source=ImageFeedApp&utm_medium=referral`) in `collectionJson`, `encodeSearchCollectionsJson`, and `encodeTopicsJson`, and return companion photographer attribution alongside `BlobResource` in `imagefeed://photo/{id}/image`.
   * Add `"enum"`, `"minimum"`, `"maximum"`, and `"default"` JSON Schema constraints and wire Spec `115` enum validators for `order_by`, `color`, `orientation`, and `content_filter`.
   * Preserve `fetched.message` in `get_photo_image` and `imagefeed://photo/{id}/image`; map local Favorites storage exceptions to a local error (not `AppError.Network`); degrade gracefully when optional stats fail in `get_photo_details` / `get_user_profile`; set `idempotentHint = false` on `get_random_photos`; replace nullable `encodeUserProfileJson(user: User, stats: UserStats?)` with a non-nullable sealed input (`AGENTS.md` Invariant 3).
4. **Test Hardening**:
   * Inject `CoroutineDispatcher` into `ImageFetchPipeline` to remove the `Dispatchers.Default` race in `ImageFetchPipelineTest`.
   * Strengthen `AgentGraphLazyInitTest` to assert zero eager repository/database creation on the real `AgentGraph`.
   * Update `AppleDatabasePathTest` to isolate/clean up any created directory under `NSFileManager` / temp paths.

## Target Files
* [`shared/src/commonMain/kotlin/com/example/imagefeed/agent/AgentHandlers.kt`](../../shared/src/commonMain/kotlin/com/example/imagefeed/agent/AgentHandlers.kt) *(split into domain handler files under `shared/src/commonMain/kotlin/com/example/imagefeed/agent/`)*
* [`shared/src/commonMain/kotlin/com/example/imagefeed/agent/ImageFetchPipeline.kt`](../../shared/src/commonMain/kotlin/com/example/imagefeed/agent/ImageFetchPipeline.kt)
* [`shared/src/commonMain/kotlin/com/example/imagefeed/agent/AgentMetro.kt`](../../shared/src/commonMain/kotlin/com/example/imagefeed/agent/AgentMetro.kt)
* [`core/model/src/commonMain/kotlin/com/example/imagefeed/model/Photo.kt`](../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/Photo.kt)
* [`shared/src/commonTest/kotlin/com/example/imagefeed/agent/ImageFetchPipelineTest.kt`](../../shared/src/commonTest/kotlin/com/example/imagefeed/agent/ImageFetchPipelineTest.kt)
* [`shared/src/commonTest/kotlin/com/example/imagefeed/agent/AgentGraphLazyInitTest.kt`](../../shared/src/commonTest/kotlin/com/example/imagefeed/agent/AgentGraphLazyInitTest.kt)
* [`core/database/src/appleTest/kotlin/com/example/imagefeed/core/database/AppleDatabasePathTest.kt`](../../core/database/src/appleTest/kotlin/com/example/imagefeed/core/database/AppleDatabasePathTest.kt)

## Wiki Impact
None *(deferred to Spec `121`)*.

## Skill Impact
None.

## Acceptance Criteria
- [x] All inline image fetches respect `IMAGE_FETCH` permits and propagate `429`/`403` cooldown triggers; all Unsplash JSON calls respect `METADATA` permits (`3` concurrent max).
- [x] `ImageFetchPipeline` streams chunked bodies capped at `MAX_IMAGE_BYTES + 1`, cancels unreferenced in-flight fetches, uses `HttpTimeout`, strips conflicting `auto=`/`fm=` params, and `ImageFetchResult` is `internal`.
- [x] `AgentHandlers` is modularized with zero Detekt suppressions, zero nullable API violations, full UTM/attribution/social-link compliance, `"enum"`/`"minimum"`/`"maximum"`/`"default"` schemas, graceful optional stats degradation, preserved error messages, and `idempotentHint = false` on `get_random_photos`.
- [x] `ImageFetchPipelineTest`, `AgentGraphLazyInitTest`, and `AppleDatabasePathTest` are deterministic and leave no host filesystem residue.
- [x] `:shared`, `:core-database`, `:core-model` tests, `ktlintCheck`, `detekt`, and Apple/Android compiles pass with zero warnings.

## Verification Plan
* **Kotlin Tests & Static Analysis:** `./gradlew :shared:allTests :core-database:allTests :core-model:allTests ktlintCheck detekt --console=plain`
* **Apple & Android Builds:** `./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64 :androidApp:assembleDebug --console=plain`

## Verification Record
* **Verified**:
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :shared:allTests :core-database:allTests :core-model:allTests --console=plain` -> `PASSED` (Android host, `macosArm64Test`, and `iosSimulatorArm64Test`)
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew ktlintCheck detekt :shared:detektMetadataCommonMain :core-model:detektMetadataCommonMain --console=plain` -> `PASSED` (0 Detekt findings)
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64 :androidApp:assembleDebug --console=plain` -> `PASSED` (0 compiler warnings)
  * `xcodegen generate --spec iosApp/project.yml` -> `PASSED`
  * `ANDROID_HOME="$HOME/Library/Android/sdk" xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGN_ALLOWED=NO` -> `BUILD SUCCEEDED`
  * `ANDROID_HOME="$HOME/Library/Android/sdk" xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGN_ALLOWED=NO` -> `BUILD SUCCEEDED`
  * Confirmed `ImageFetchResult` is absent from `shared/build/SwiftExport/**`.
* **Unverified / Gaps**: `None.`
