# 102 — Lite KMP Widget Module (`:shared-widget`)

* **Status:** Implemented (Final)
* **Parent Research:** [`daily_random_photo_home_widget.md`](../researches/daily_random_photo_home_widget.md)
* **Wave:** 1 (parallel with 101)
* **Depends On:** None
* **Disjoint Ownership:** `settings.gradle.kts`, `core/network/**` (`RandomPhotoApi.kt` + tests), `feature/feed/**` (`FeedApiClient.kt`, `FeedModule.kt`, tests reusing `RandomPhotoApi`), `shared-widget/**` *(new module)*

## Overview / Problem
Home/desktop widgets need Unsplash random-photo fetching, `ixid`-safe URL sizing (`PhotoUrls.getOptimalUrl`), `BuildKonfig.UNSPLASH_API_KEY` authentication, and `AppError` mapping without duplicating DTOs in Swift or pulling Room, native `sqlite-bundled`, `:core-mvi`, or all six feature modules into memory-constrained widget extensions (~30 MB WidgetKit Jetsam cap) or Android background workers.

## Options Evaluated
| Option | Approach | Verdict | Rationale |
| :--- | :--- | :---: | :--- |
| **A. Full `:shared`** | Link `shared.framework` / `ApplicationGraph` into widgets | Rejected | Bundles Room + `sqlite-bundled`, `:core-mvi`, and 6 feature modules; high WidgetKit memory risk |
| **B. Native Swift `URLSession`** | Duplicate `Photo` DTOs, URL sanitizer, and secrets in Swift | Rejected | Duplicates KMP models, query sanitization, and API key handling outside `BuildKonfig` |
| **C. Lite `:shared-widget`** | Slim KMP module over `:core-model` + `:core-network` with `WidgetGraph` | **Selected** | Zero DTO duplication; reuses `BuildKonfig` + `createUnsplashHttpClient()` + `AppError` without Room or features |

## Architecture / Workstreams
1. **Shared `RandomPhotoApi` Extraction (`:core-network`, `:feature-feed`)**:
   * Add `RandomPhotoApi` interface and `KtorRandomPhotoApi(client: HttpClient)` in `core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/RandomPhotoApi.kt` (matching `PhotoDownloadTracker` style), exposing `suspend fun getRandomPhotos(orientation: String? = null, query: String? = null, count: Int? = null): List<Photo>` calling `GET photos/random`.
   * Refactor `FeedApiClient` and `FeedModule` in `:feature-feed` to delegate `getRandomPhotos(...)` to `RandomPhotoApi` while preserving existing `:feature-feed` APIs and tests.
2. **New `:shared-widget` KMP Module (`settings.gradle.kts`, `shared-widget/build.gradle.kts`)**:
   * Register `include(":shared-widget")` in `settings.gradle.kts`.
   * Apply `libs.plugins.imagefeed.kmp.library`, `libs.plugins.kotlin.serialization`, and `libs.plugins.imagefeed.metro` with `android { namespace = "com.example.imagefeed.widget" }`.
   * Depend **only** on `api(project(":core-model"))`, `implementation(project(":core-network"))`, `implementation(libs.kotlinx.coroutines.core)`, and `implementation(libs.kotlin.serialization.json)`—never `:core-database`, `:core-mvi`, `:shared`, or any `:feature-*` module (`FavoritesDatabase` remains untouched at `version = 1`).
   * Configure Apple `KotlinNativeTarget` static framework output: `baseName = "WidgetShared"`, `isStatic = true`, `export(dependencies.project(":core-model"))`.
3. **Isolated Metro Graph (`WidgetScope`, `WidgetModule`, `WidgetGraph`, `WidgetMetroHelper`)**:
   * Define `@Scope @HiddenFromObjC annotation class WidgetScope`, `@BindingContainer internal object WidgetModule` (providing `HttpClient` via `createUnsplashHttpClient()`, `RandomPhotoApi` via `KtorRandomPhotoApi`, `TimeSource.WithComparableMarks = TimeSource.Monotonic`, and `DailyPhotoCoordinator`), and `@SingleIn(WidgetScope::class) @DependencyGraph(scope = WidgetScope::class, bindingContainers = [WidgetModule::class]) internal interface WidgetGraph`.
   * Expose `object WidgetMetroHelper` as the single platform entry point:
     * `suspend fun resolveDailyPhoto(localDateKey: String, cache: DailyPhotoCache = DailyPhotoCache.Empty, forceRefresh: Boolean = false): DailyPhotoResult`
     * `fun decodeCachedPhoto(cachedJson: String): DecodePhotoResult` (sharing the module's lenient `Json` serializer so Android/Swift never duplicate JSON config, with non-nullable parameters and return types).
4. **`DailyPhotoCoordinator` & Unsplash-Compliant Quota Guard**:
   * Accept caller-computed `localDateKey: String` (`YYYY-MM-DD`, supplied by `java.time.LocalDate.now()` on Android and `Calendar.current` on Apple) to avoid adding `kotlinx-datetime`.
   * Decode `cachedJson` defensively (corrupted/schema-drifted JSON returns `null` and falls back to fetch without crashing).
   * Return `DailyPhotoResult.Success(photo, photoJson, localDateKey, isFromCache = true)` with zero network calls when `!forceRefresh && cachedDateKey == localDateKey && cachedPhoto != null`.
   * When stale or `forceRefresh == true`: fetch `randomPhotoApi.getRandomPhotos(count = 1)` (`count = 1` ensures Unsplash returns a JSON array `List<Photo>`), return `DailyPhotoResult.Success(photo, serializedJson, localDateKey, isFromCache = false)` on non-empty result, or catch exceptions (rethrowing `CancellationException`) and map via `Throwable.toAppError()` into `DailyPhotoResult.Error(error, fallbackPhoto, fallbackPhotoJson, fallbackDateKey)` preserving any valid persisted photo so widgets never blank out on offline/rate-limit errors.
   * Guard `forceRefresh` with a `kotlinx.coroutines.sync.Mutex` + injectable `TimeSource.WithComparableMarks` (`defaultCooldown = 10.seconds`, configurable in tests) and an in-flight flag—**never holding the `Mutex` across suspending network calls**—so rapid taps within cooldown or overlapping refreshes return the valid cached photo (or `Error` if uncached) without burning Unsplash demo quota.
   * **Unsplash Compliance**: Persists/returns JSON metadata only (zero disk image caching, zero `ixid` mutation) and **never** calls `PhotoDownloadTracker`.

## Target Files
* `settings.gradle.kts`
* `core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/RandomPhotoApi.kt` *(new)*
* `core/network/src/commonTest/kotlin/com/example/imagefeed/core/network/RandomPhotoApiTest.kt` *(new)*
* `feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/data/FeedApiClient.kt`
* `feature/feed/src/commonMain/kotlin/com/example/imagefeed/feed/di/FeedModule.kt`
* `feature/feed/src/commonTest/**` (update `FeedApiClientTest` / `FeedModule` fakes if needed)
* `shared-widget/build.gradle.kts` *(new)*
* `shared-widget/src/commonMain/kotlin/com/example/imagefeed/widget/DailyPhotoCoordinator.kt` *(new)*
* `shared-widget/src/commonMain/kotlin/com/example/imagefeed/widget/DailyPhotoResult.kt` *(new)*
* `shared-widget/src/commonMain/kotlin/com/example/imagefeed/widget/di/WidgetMetro.kt` *(new)*
* `shared-widget/src/commonTest/kotlin/com/example/imagefeed/widget/DailyPhotoCoordinatorTest.kt` *(new)*

## Wiki Impact
[Architecture & Modules](../../wiki/architecture-and-modules.md) (document `:shared-widget` lite KMP module, `WidgetGraph`, and `RandomPhotoApi` in `:core-network`), [Business Rules](../../wiki/business-rules.md) (daily widget quota/cooldown and zero-download-tracking rules), [ADR Index](../../wiki/adr-index.md) (record lite `:shared-widget` graph decision).

## Skill Impact
None.

## Acceptance Criteria
- [x] `:shared-widget` builds cleanly without depending on `:core-database`, `:core-mvi`, `:shared`, or any `:feature-*` module, and exports `WidgetShared.framework` (with `:core-model` exported) for `iosArm64`, `iosSimulatorArm64`, and `macosArm64`.
- [x] `RandomPhotoApi` in `:core-network` is shared by both `:feature-feed` and `:shared-widget`; `:feature-feed:allTests` passes with zero behavior regressions.
- [x] `DailyPhotoCoordinator` returns cached metadata with zero network calls when `cachedDateKey == localDateKey` and `!forceRefresh`, fetches 1 random photo on day rollover or `forceRefresh`, handles corrupted JSON gracefully, and preserves fallback photo metadata on API/network failures.
- [x] `forceRefresh` cooldown (`TestTimeSource`) and in-flight coalescing prevent duplicate network requests without holding `Mutex` across network I/O; zero `PhotoDownloadTracker` calls occur.
- [x] Zero compiler, `ktlint`, or `detekt` warnings.

## Verification Record
* **Verified:**
  * `./gradlew :core-network:allTests :feature-feed:allTests :shared-widget:allTests :shared-widget:ktlintCheck :core-network:ktlintCheck :feature-feed:ktlintCheck` — `BUILD SUCCESSFUL` (10 tests in `:shared-widget:allTests` on Android host, `iosSimulatorArm64`, and `macosArm64`, including `WidgetMetroHelper.resolveDailyPhoto` `WidgetGraph` instantiation on cache hit).
  * `./gradlew :shared-widget:compileKotlinIosSimulatorArm64 :shared-widget:compileKotlinMacosArm64 :shared-widget:linkDebugFrameworkIosSimulatorArm64 :shared-widget:linkDebugFrameworkMacosArm64 ktlintCheck detekt` — `BUILD SUCCESSFUL`; inspected `WidgetShared.h` confirming `DailyPhotoCache`, `DecodePhotoResult`, `DailyPhotoResult`, and `WidgetMetroHelper` export cleanly.
  * `xcodegen generate --spec iosApp/project.yml` and `xcodebuild` for `iosApp` and `macosApp` — `** BUILD SUCCEEDED **`.
* **Unverified / Gaps:**
  * Live Unsplash API requests from `WidgetMetroHelper.resolveDailyPhoto` (covered by `MockEngine` in `:core-network` and fake `RandomPhotoApi` in `:shared-widget`; live widget integration deferred to Specs `103`/`104`).
  * Empirical WidgetKit extension peak RSS memory with `WidgetShared.framework` and Swift/Glance call-site compilation (deferred to Specs `103`/`104`).

## Verification Plan
* **Shared & Module Tests**: `./gradlew :core-network:allTests :feature-feed:allTests :shared-widget:allTests` (covering `RandomPhotoApi` with `MockEngine`, `DailyPhotoCoordinator` cache hits, rollover misses, corrupted cache fallback, error fallback preservation, and `TestTimeSource` force-refresh cooldown).
* **Apple K/N & Host Platform Builds**: `./gradlew :shared-widget:compileKotlinIosSimulatorArm64 :shared-widget:compileKotlinMacosArm64 :androidApp:assembleDebug ktlintCheck detekt`, plus `xcodegen generate --spec iosApp/project.yml` and `xcodebuild` for `iosApp` and `macosApp` to verify `:feature-feed` changes compile end-to-end.
