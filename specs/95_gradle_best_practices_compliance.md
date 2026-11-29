# Specification 95: Gradle Best Practices Compliance & Build Hardening

**Status:** Approved

* **Depends On:** [Spec 78](archive/78_gradle_build_logic_convention_plugins.md) ([ADR-11](../wiki/adr-index.md))
* **Target Files:**
  * [`gradle/wrapper/gradle-wrapper.properties`](../gradle/wrapper/gradle-wrapper.properties)
  * [`gradle/libs.versions.toml`](../gradle/libs.versions.toml)
  * [`settings.gradle.kts`](../settings.gradle.kts)
  * [`build-logic/settings.gradle.kts`](../build-logic/settings.gradle.kts)
  * [`build-logic/convention/build.gradle.kts`](../build-logic/convention/build.gradle.kts)
  * [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt)
  * `build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/KmpFeatureConventionPlugin.kt` *(new)*
  * `build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt` *(new)*
  * [`androidApp/build.gradle.kts`](../androidApp/build.gradle.kts)
  * [`core/network/build.gradle.kts`](../core/network/build.gradle.kts)
  * [`core/database/build.gradle.kts`](../core/database/build.gradle.kts)
  * [`shared/build.gradle.kts`](../shared/build.gradle.kts)
  * [`feature/collections/build.gradle.kts`](../feature/collections/build.gradle.kts)
  * [`feature/details/build.gradle.kts`](../feature/details/build.gradle.kts)
  * [`feature/favorites/build.gradle.kts`](../feature/favorites/build.gradle.kts)
  * [`feature/feed/build.gradle.kts`](../feature/feed/build.gradle.kts)
  * [`feature/profile/build.gradle.kts`](../feature/profile/build.gradle.kts)
  * [`feature/search/build.gradle.kts`](../feature/search/build.gradle.kts)
  * [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md), [`README.md`](../README.md), [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md), [`.agents/skills/kmp-architecture/SKILL.md`](../.agents/skills/kmp-architecture/SKILL.md), [`.agents/skills/kmp-testing/SKILL.md`](../.agents/skills/kmp-testing/SKILL.md) *(if Option A in Workstream D is selected)*

---

## 1. Overview & Problem Statement

An audit of the Gradle 9.9.2 build against the official Gradle Best Practices catalog identified **2 High**, **7 Medium** (including 1 standing wrapper-verification item), and **1 optional Recommendation** finding across security, lazy provider wiring, dependency resolution, project structure, convention plugins, and build-logic testing:

1. **Wrapper Checksum Missing (`High` — `validate_gradle_checksum`)**: [`gradle-wrapper.properties`](../gradle/wrapper/gradle-wrapper.properties) omits `distributionSha256Sum` for `gradle-9.9.2-bin.zip`, and `gradle-wrapper.jar` requires checksum verification against Gradle's published release (`validate_wrapper_checksum`, Medium standing advice).
2. **Configuration-Time Provider Evaluation (`High` — `avoid_provider_get_outside_task_action`)**: [`AndroidSdkConfig.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt#L41-L51) evaluates `providers.fileContents(...).asText.orNull` during configuration when called at the top level of [`androidApp/build.gradle.kts`](../androidApp/build.gradle.kts#L11) and [`core/network/build.gradle.kts`](../core/network/build.gradle.kts#L11).
3. **Unpinned Build-Logic JDK Toolchain (`Medium` — `builds_should_be_reproducible`)**: [`build-logic/convention/build.gradle.kts`](../build-logic/convention/build.gradle.kts#L11-L20) uses `sourceCompatibility`/`targetCompatibility` without a `java { toolchain { languageVersion = ... } }` or `kotlin { jvmToolchain(21) }` block, tying `:convention` JAR compilation to local `JAVA_HOME`.
4. **Duplicate Coordinate Declaration (`Medium` — `avoid_duplicate_dependencies`)**: [`core/network/build.gradle.kts`](../core/network/build.gradle.kts#L21-L22) declares both `api(libs.ktor.client.core)` and `implementation(libs.bundles.ktor.common)`, where `ktor-common` in [`libs.versions.toml`](../gradle/libs.versions.toml#L114-L119) already contains `ktor-client-core`.
5. **Unfiltered Multi-Repository Resolution (`Medium` — `use_content_filtering`)**: [`settings.gradle.kts`](../settings.gradle.kts#L3-L15) and [`build-logic/settings.gradle.kts`](../build-logic/settings.gradle.kts#L2-L15) declare multiple repositories (`google()`, `mavenCentral()`, `gradlePluginPortal()`) without `content { }` or `exclusiveContent { }` blocks.
6. **Empty Intermediate Projects (`Medium` — `avoid_empty_projects`)**: [`settings.gradle.kts`](../settings.gradle.kts#L19-L28) uses nested `include(":core:*")` and `include(":feature:*")` paths with no `core/build.gradle.kts` or `feature/build.gradle.kts`, synthesizing empty `:core` and `:feature` Gradle projects.
7. **Repeated Feature Build Configuration (`Medium` — `use_convention_plugins`)**: All six `:feature:*` build scripts duplicate the same plugin set (`imagefeed.kmp.library`, `kotlin.serialization`, `imagefeed.metro`), `commonMain` dependencies, and `commonTest` dependencies.
8. **Untested Custom Plugins (`Medium` — `test_custom_types_with_testkit`)**: `build-logic/convention` defines five custom `Plugin<Project>` classes with no `gradleTestKit()` dependency and no `GradleRunner` functional tests.

---

## 2. Options Evaluated

### A. Empty Intermediate Projects (`:core` / `:feature` Containers)
* **Option A (Recommended): Flat Logical Project Names Mapped via `.projectDir`**
  * Replace nested includes in [`settings.gradle.kts`](../settings.gradle.kts) with flat project names (`include(":core-model")`, `project(":core-model").projectDir = file("core/model")`, and similarly `:core-mvi`, `:core-network`, `:core-database`, `:feature-feed`, `:feature-details`, `:feature-favorites`, `:feature-search`, `:feature-collections`, `:feature-profile`), eliminating the empty `:core` and `:feature` synthetic projects while preserving the existing physical folder layout.
  * *Trade-off:* Updates `project(":...")` coordinates across 9 `build.gradle.kts` files, plus module path references in `wiki/`, `README.md`, and `.agents/skills/` (note: [`iosApp/project.yml`](../iosApp/project.yml) only invokes `:shared:embedAndSignAppleFrameworkForXcode` and is unaffected).
* **Option B: Retain `:core:*` / `:feature:*` Nested Paths**
  * Keep hierarchical project paths as a deliberate grouping convention. Leaves `avoid_empty_projects` unresolved in future Gradle audits.

### B. Lazy `UNSPLASH_API_KEY` Wiring in `:core:network`
* **Option A (Recommended): Replace `BuildKonfig` DSL with a `Provider`-Backed Task or `BuildKonfig` Property Wiring**
  * Inspect `com.codingfeline.buildkonfig` (`0.24.1`) task/DSL types during execution: if its underlying generation task exposes a `Property`/`MapProperty` input, wire `localPropertyProvider("unsplash.api.key")` lazily into the task; otherwise, replace `BuildKonfig` in `:core:network` with a minimal `@CacheableTask` Kotlin source generator task in `build-logic` accepting `@get:Input abstract val unsplashApiKey: Property<String>` wired directly from `localPropertyProvider("unsplash.api.key")`.
  * *Benefit:* Eliminates the last configuration-time `.orNull` call (`avoid_provider_get_outside_task_action`) while keeping `local.properties` configuration-cache-tracked (`ADR-01`) and preserving the generated `com.example.imagefeed.core.network.BuildKonfig.UNSPLASH_API_KEY` API.
* **Option B: Keep `BuildKonfig` `buildConfigField(Type.STRING, ...)` with Isolated Eager Helper**
  * Only migrate `androidApp`'s `GOOGLE_MAPS_API_KEY` to `androidComponents.onVariants` (`MapProperty`) and leave `BuildKonfig` consuming a `String` at configuration time. Does not fully clear `avoid_provider_get_outside_task_action`.

---

## 3. Architecture & Workstreams

### Workstream A: Wrapper Checksums & Reproducible `build-logic` Toolchain
1. Verify `gradle/wrapper/gradle-wrapper.jar` against a fresh trusted Gradle `9.9.2` wrapper generation (`./gradlew wrapper --gradle-version 9.9.2 --distribution-type bin` / SHA-256 verification against official Gradle `9.9.2` checksums).
2. Pin `distributionSha256Sum` for `gradle-9.9.2-bin.zip` in [`gradle/wrapper/gradle-wrapper.properties`](../gradle/wrapper/gradle-wrapper.properties).
3. In [`build-logic/convention/build.gradle.kts`](../build-logic/convention/build.gradle.kts), replace `sourceCompatibility`/`targetCompatibility` and manual `compilerOptions.jvmTarget` with `java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }` and `kotlin { jvmToolchain(21) }` so `:convention` compiles deterministically regardless of host `JAVA_HOME`.

### Workstream B: Lazy Provider Wiring for `local.properties`
1. In [`AndroidSdkConfig.kt`](../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt), replace `Project.readLocalProperty(key: String): String` (which invokes `.orNull` during configuration) with `Project.localPropertyProvider(key: String): Provider<String>`, chaining `providers.fileContents(isolated.rootProject.projectDirectory.file("local.properties")).asText.map { ... }.orElse("")`.
2. In [`androidApp/build.gradle.kts`](../androidApp/build.gradle.kts), remove the top-level `readLocalProperty` call and `defaultConfig { manifestPlaceholders[...] }` assignment; instead register `androidComponents { onVariants { variant -> variant.manifestPlaceholders.put("GOOGLE_MAPS_API_KEY", googleMapsApiKey) } }` using `localPropertyProvider("google.maps.api.key")`.
3. In `:core:network`, wire `localPropertyProvider("unsplash.api.key")` lazily to `BuildKonfig` generation per **Options Evaluated §2.B** without calling `.get()` / `.orNull` during configuration.

### Workstream C: Dependency Hygiene & Repository Content Filtering
1. **Eliminate Duplicate `ktor-client-core` (`avoid_duplicate_dependencies`)**:
   * In [`gradle/libs.versions.toml`](../gradle/libs.versions.toml), remove `"ktor-client-core"` from `[bundles] ktor-common` (since `:core:network` exposes `api(libs.ktor.client.core)` and every `:feature:*` module depends on `:core:network`, or add explicit `implementation(libs.ktor.client.core)` only where `:core:network` is absent). Verify `:core:network` declares `api(libs.ktor.client.core)` once and `implementation(libs.bundles.ktor.common)` without duplicating `io.ktor:ktor-client-core`.
2. **Repository Content Filtering (`use_content_filtering`)**:
   * In [`settings.gradle.kts`](../settings.gradle.kts) and [`build-logic/settings.gradle.kts`](../build-logic/settings.gradle.kts), add `exclusiveContent` / `content { }` filters to `pluginManagement.repositories` and `dependencyResolutionManagement.repositories` so Android/Google artifacts resolve exclusively from `google()`, plugin-only artifacts resolve from `gradlePluginPortal()` as needed, and remaining JVM/KMP libraries resolve from `mavenCentral()`.
   * Validate full cold resolution with `./gradlew --refresh-dependencies` across both the main build and `build-logic`.
3. **Catalog Naming Consistency (`name_version_catalog_entries`, optional polish)**:
   * Normalize `ktor-client-contentNegotiation` → `ktor-client-content-negotiation` and `kotlin-coroutines-core` → `kotlinx-coroutines-core` in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) and update callers if desired.

### Workstream D: Convention Plugin Consolidation & Flat Project Structure
1. **Extract `imagefeed.kmp.feature` (`use_convention_plugins`)**:
   * Add `KmpFeatureConventionPlugin.kt` in `build-logic/convention` (registered as `imagefeed.kmp.feature` and aliased in `gradle/libs.versions.toml`) applying `imagefeed.kmp.library`, `org.jetbrains.kotlin.plugin.serialization`, and `imagefeed.metro`, and wiring the shared `commonMain` (`:core:model`, `:core:mvi`, `:core:network`, `androidx.lifecycle.viewmodel`, `kotlinx.coroutines.core`, `bundles.ktor.common`, `kotlin.serialization.json`) and `commonTest` (`kotlin("test")`, `kotlinx.coroutines.test`, `ktor.client.mock`) dependencies.
   * Migrate all six feature modules (`collections`, `details`, `favorites`, `feed`, `profile`, `search`) to `alias(libs.plugins.imagefeed.kmp.feature)`, retaining only module-specific extras (such as `namespace` and `:core:database` in `details` and `favorites`).
2. **Eliminate Empty `:core` & `:feature` Projects (`avoid_empty_projects`)**:
   * Apply **Options Evaluated §2.A Option A**: switch `settings.gradle.kts` to flat project names (`:core-model`, `:core-mvi`, `:core-network`, `:core-database`, `:feature-feed`, `:feature-details`, `:feature-favorites`, `:feature-search`, `:feature-collections`, `:feature-profile`) mapped via `.projectDir`, and update all `project(":...")` references in `build.gradle.kts` files and `build-logic` convention plugins.

### Workstream E: Gradle TestKit Functional Suite for `build-logic`
1. Add `testImplementation(gradleTestKit())` and `testImplementation(kotlin("test"))` (with JUnit Jupiter / `useJUnitPlatform()`) in [`build-logic/convention/build.gradle.kts`](../build-logic/convention/build.gradle.kts).
2. Create `ConventionPluginsTest.kt` using `GradleRunner` to verify plugin application, configuration-cache compatibility, ktlint/detekt task wiring (`imagefeed.quality`), KMP/feature dependency wiring (`imagefeed.kmp.library`, `imagefeed.kmp.feature`), Metro extension defaults (`imagefeed.metro`), and Android convention SDK/toolchain wiring (`imagefeed.android.application`, `imagefeed.android.test`).

---

## 4. Constraints, Wiki & Skill Impact

* **Constraints & Invariants**:
  * Preserve `build-logic:convention` single-classloader contract (`compileOnly` dependencies in `build-logic`, `apply false` in root [`build.gradle.kts`](../build.gradle.kts), zero `subprojects {}` blocks; `ADR-11`).
  * Preserve `org.gradle.unsafe.isolated-projects=true` unset in `gradle.properties` until KSP `2.3.6` `nonSelfDeps` is fixed upstream ([`ISS-006`](../wiki/issue-log.md#L29-L33), [`architecture-and-modules.md`](../wiki/architecture-and-modules.md#L100)), while ensuring all non-KSP modules continue passing strict Isolated Projects.
  * Preserve `ADR-01` (`local.properties` never committed; missing `local.properties` falls back cleanly to `""` without failing Gradle sync or CI builds).
* **Wiki Impact**:
  * Update [`wiki/architecture-and-modules.md`](../wiki/architecture-and-modules.md) §1 and §5 to reflect `imagefeed.kmp.feature`, lazy `localPropertyProvider`, `build-logic` TestKit verification, and flat project paths (`:core-*`, `:feature-*`), while preserving the Isolated Projects status bullet.
* **Skill Impact**:
  * Update [`.agents/skills/verification-and-linting/SKILL.md`](../.agents/skills/verification-and-linting/SKILL.md) to include `./gradlew -p build-logic :convention:test` alongside `:convention:ktlintCheck`, and update `:core:*` / `:feature:*` task path examples in `verification-and-linting`, `kmp-architecture`, and `kmp-testing`.

---

## 5. Acceptance Criteria

- [ ] `gradle/wrapper/gradle-wrapper.properties` includes the verified `distributionSha256Sum` for `gradle-9.9.2-bin.zip`, and `gradle-wrapper.jar` matches the trusted Gradle `9.9.2` distribution.
- [ ] `build-logic/convention/build.gradle.kts` pins JDK 21 via `java { toolchain { ... } }` and `kotlin { jvmToolchain(21) }`.
- [ ] Zero `.get()` / `.orNull` / `.isPresent` calls on Gradle `Provider` or `Property` instances occur outside task actions across `build-logic/` and all `*.gradle.kts` scripts (`GOOGLE_MAPS_API_KEY` and `UNSPLASH_API_KEY` remain configuration-cache safe and fall back to `""` when `local.properties` is absent).
- [ ] `core/network/build.gradle.kts` declares `io.ktor:ktor-client-core` once (no duplicate `api` + `implementation` coordinate via `bundles.ktor.common`).
- [ ] All multi-repository `repositories {}` blocks in `settings.gradle.kts` and `build-logic/settings.gradle.kts` declare `content { }` or `exclusiveContent { }` filters and resolve cleanly on a cold `--refresh-dependencies` run.
- [ ] All six `:feature-*` modules consume the `imagefeed.kmp.feature` convention plugin without duplicated plugin or base dependency blocks.
- [ ] `settings.gradle.kts` creates zero empty intermediate projects (no synthesized `:core` or `:feature` containers).
- [ ] `build-logic/convention` includes a passing `GradleRunner` TestKit functional test suite covering all registered convention plugins (`./gradlew -p build-logic :convention:test`).
- [ ] Re-running the `/gradle-best-practices` audit reports **0 High** and **0 actionable Medium** issues.

---

## 6. Verification Plan

1. **Build-Logic Lint & TestKit Suite**:
   * `./gradlew -p build-logic :convention:ktlintCheck :convention:test`
2. **Cold Dependency Resolution & Configuration Cache**:
   * `./gradlew :androidApp:assembleDebug --refresh-dependencies` (and second run verifying configuration cache reuse)
3. **Shared KMP, Android & Quality Gates**:
   * `./gradlew allTests`
   * `./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin`
   * `./gradlew ktlintCheck detekt`
4. **Apple Platform Compilation**:
   * `./gradlew :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64`
   * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build`
   * `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS' build`
5. **Re-Audit**:
   * Re-run `/gradle-best-practices` audit checks against all modified files to confirm every finding is resolved.
