# 98 — Photo Details Shared TTL Cache

* **Status:** Implemented (Final)
* **Parent Research:** [`detachable_photo_detail_window.md`](../researches/detachable_photo_detail_window.md)
* **Wave:** 1 (parallel with 99, 100)
* **Depends On:** None
* **Disjoint Ownership:** `feature/details/**` only (no Swift, no `android/**`, no `androidApp/**`)

## Overview / Problem
Opening a detached window instantiates a fresh `PhotoDetailsViewModel`, which immediately calls `getPhotoDetails(photoId)` and `getPhotoStats(photoId)` even when the source window just loaded them. Add a bounded, concurrency-safe in-memory TTL cache inside the `@SingleIn(AppScope)` details repository to avoid duplicate Unsplash API quota consumption on detach while honoring HTTP `Cache-Control` and explicit `Retry` refreshes.

## Architecture / Workstreams
1. **HTTP `Cache-Control` & `Age` Parsing (`PhotoDetailsApiClient`)**:
   * Inspect Ktor's `HttpResponse` headers (`HttpHeaders.CacheControl`, `HttpHeaders.Age`) before deserializing the response body, returning the parsed payload together with its resolved TTL (`Duration`). Preserve existing `getPhotoDetails(id)` / `getPhotoStats(id)` convenience signatures (or update tests consistently) so existing `PhotoDetailsApiClientTest` assertions remain clean.
   * Parse `Cache-Control` directives case-insensitively across all `HttpHeaders.CacheControl` header values (`response.headers.getAll(HttpHeaders.CacheControl)`) and comma-separated tokens, matching exact `max-age=<N>` (not `s-maxage`), with `no-cache` / `no-store` taking precedence over `max-age` if both appear. Subtract integer `Age` seconds when present (missing, non-numeric, or negative `Age` is treated as `0`):

   | Response Header Condition | Resolved TTL |
   | :--- | :--- |
   | `no-cache` or `no-store` directive present | `120s` (fallback) |
   | Missing `Cache-Control`, missing/malformed/negative `max-age` | `120s` (fallback) |
   | `max-age=0` or `(max-age - Age) <= 0` | `120s` (fallback) |
   | `0 < (max-age - Age) < 60` | `60s` (clamped min) |
   | `60 <= (max-age - Age) <= 300` | `(max-age - Age)` seconds |
   | `(max-age - Age) > 300` | `300s` (clamped max) |

2. **Bounded Repository TTL Cache (`PhotoDetailsRepository`, `PhotoDetailsRepositoryImpl`, `PhotoDetailsModule`)**:
   * Add `forceRefresh: Boolean = false` to `PhotoDetailsRepository.getPhotoDetails(id: String, forceRefresh: Boolean = false)` and `getPhotoStats(id: String, forceRefresh: Boolean = false)` (default `false` preserves existing fakes/callers).
   * Maintain separate `details` (`Photo`) and `stats` (`PhotoStats`) LRU maps in `PhotoDetailsRepositoryImpl` (`maxEntries = 32` each). Cache hits promote the key to most-recently-used; inserting a 33rd unique key evicts the eldest entry. Expired entries (`expiresAt.hasPassedNow()`) are evicted on lookup and treated as cache misses without extending TTL.
   * Synchronize map reads, writes, and LRU eviction with `kotlinx.coroutines.sync.Mutex` (`CacheLock` in `:core-model` is `internal`). **Do not hold the `Mutex` across suspending network calls** so concurrent `details` + `stats` requests or distinct `photoId` fetches do not serialize.
     * > **Implementation Note:** Replaced `Mutex` in the implementation with an injected single-concurrency coroutine dispatcher (`Dispatchers.Default.limitedParallelism(1)` via `withContext(dispatcher)` in `TtlLruCache`) so map operations are serialized without a lock primitive and without blocking network I/O.
   * Inject `timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic` (wired explicitly or via default in `PhotoDetailsModule`; `kotlin.time.TestTimeSource` in `commonTest`).
   * Never cache thrown exceptions or failed HTTP responses. When `forceRefresh = true`, bypass any cached entry and overwrite the entry on success.
3. **Explicit Retry Bypass (`PhotoDetailsViewModel`)**:
   * Update `loadDetails(forceRefresh: Boolean = false)` so `PhotoDetailsIntent.LoadDetails` passes `forceRefresh = false` and `PhotoDetailsIntent.Retry` passes `forceRefresh = true` to both `repository.getPhotoDetails(photoId, forceRefresh)` and `repository.getPhotoStats(photoId, forceRefresh)`. (Android `PhotoDetailsScreen` already dispatches `PhotoDetailsIntent.Retry`; Apple's `PhotoDetailsView` Retry button is wired to `viewModel.retry()` in Spec 99.)
4. **Unsplash API Compliance**:
   * Caches short-lived JSON metadata/stats in memory only—zero disk image caching, zero `ixid` mutation (`AGENTS.md` invariant 4).

## Target Files
* `feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/PhotoDetailsApiClient.kt`
* `feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/PhotoDetailsRepository.kt`
* `feature/details/src/commonMain/kotlin/com/example/imagefeed/details/data/PhotoDetailsRepositoryImpl.kt`
* `feature/details/src/commonMain/kotlin/com/example/imagefeed/details/di/PhotoDetailsModule.kt`
* `feature/details/src/commonMain/kotlin/com/example/imagefeed/presentation/details/PhotoDetailsViewModel.kt`
* `feature/details/src/commonTest/**` (`PhotoDetailsApiClientTest.kt`, `PhotoDetailsViewModelTest.kt`, new repository TTL cache tests)

## Wiki Impact
[Architecture & Modules](../../wiki/architecture-and-modules.md), [Performance & Memory](../../wiki/performance-and-memory.md).

## Skill Impact
None.

## Acceptance Criteria
- [x] Second `getPhotoDetails`/`getPhotoStats` for the same `photoId` within TTL performs zero network calls.
- [x] TTL parsing, `Age` subtraction, `[60s, 300s]` clamping, `120s` fallback (`no-cache`, `no-store`, `0`, missing/malformed), and `s-maxage` non-collision behave per the table above (`TestTimeSource` tests).
- [x] Post-TTL expiry re-fetches, access-order promotion, and LRU eviction at the 33rd entry are verified in `commonTest`.
- [x] Exceptions/failed responses are never cached; `PhotoDetailsIntent.Retry` passes `forceRefresh = true` and bypasses cached entries.
- [x] Map access is serialized (`Dispatchers.Default.limitedParallelism(1)` in `TtlLruCache`, replacing `Mutex`) without serializing network I/O; zero compiler or linter warnings.

## Verification Plan
* `commonTest` (`./gradlew :feature-details:allTests`) covering API client header parsing, repository TTL/LRU/`TestTimeSource` behavior, concurrent access, and `PhotoDetailsViewModel` `Retry` `forceRefresh = true`.
* Shared KMP build & verification for both Android and iOS (`./gradlew :shared:allTests :androidApp:assembleDebug ktlintCheck detekt` + `xcodegen generate --spec iosApp/project.yml` and `xcodebuild` for `iosApp` and `macosApp` per `.agents/skills/verification-and-linting/SKILL.md`).

## Verification Record
* **Verified:**
  * `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :feature-details:allTests :shared:allTests :androidApp:assembleDebug ktlintCheck detekt` → `BUILD SUCCESSFUL` (Android host tests, `iosSimulatorArm64Test`, `macosArm64Test`, Android debug APK, ktlint, detekt).
  * `ANDROID_HOME="$HOME/Library/Android/sdk" xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO` → `** BUILD SUCCEEDED **`.
  * `ANDROID_HOME="$HOME/Library/Android/sdk" xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO` → `** BUILD SUCCEEDED **`.
* **Unverified / Gaps:**
  * Live Unsplash API responses and runtime multi-window detach flows were not executed against a live server (HTTP tests use Ktor `MockEngine`; multi-window UI wiring is delivered in Specs 99 and 100).
