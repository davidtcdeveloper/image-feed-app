# Specification 95: Gradle Best Practices Compliance & Build Hardening

**Status:** Implemented (Final)

* **Depends On:** [Spec 78](78_gradle_build_logic_convention_plugins.md) ([ADR-11](../../wiki/adr-index.md))
* **Target Files:**
  * [`gradle/wrapper/gradle-wrapper.properties`](../../gradle/wrapper/gradle-wrapper.properties)
  * [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml)
  * [`settings.gradle.kts`](../../settings.gradle.kts)
  * [`build-logic/settings.gradle.kts`](../../build-logic/settings.gradle.kts)
  * [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts)
  * [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt)
  * [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/GenerateBuildKonfigTask.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/GenerateBuildKonfigTask.kt) *(new)*
  * [`build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/KmpFeatureConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/KmpFeatureConventionPlugin.kt) *(new)*
  * [`build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) *(new)*
  * [`build-logic/gradle.properties`](../../build-logic/gradle.properties) *(new)*
  * [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts)
  * [`core/network/build.gradle.kts`](../../core/network/build.gradle.kts)
  * [`core/database/build.gradle.kts`](../../core/database/build.gradle.kts)
  * [`core/mvi/build.gradle.kts`](../../core/mvi/build.gradle.kts)
  * [`shared/build.gradle.kts`](../../shared/build.gradle.kts)
  * [`feature/collections/build.gradle.kts`](../../feature/collections/build.gradle.kts)
  * [`feature/details/build.gradle.kts`](../../feature/details/build.gradle.kts)
  * [`feature/favorites/build.gradle.kts`](../../feature/favorites/build.gradle.kts)
  * [`feature/feed/build.gradle.kts`](../../feature/feed/build.gradle.kts)
  * [`feature/profile/build.gradle.kts`](../../feature/profile/build.gradle.kts)
  * [`feature/search/build.gradle.kts`](../../feature/search/build.gradle.kts)
  * [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md), [`README.md`](../../README.md), [`.agents/skills/verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md), [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md), [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md)

---

## 1. Overview & Problem Statement

An audit of the Gradle 9.9.2 build against the official Gradle Best Practices catalog identified **2 High**, **7 Medium** (including 1 standing wrapper-verification item), and **1 optional Recommendation** finding across security, lazy provider wiring, dependency resolution, project structure, convention plugins, and build-logic testing:

1. **Wrapper Checksum Missing (`High` — `validate_gradle_checksum`)**: [`gradle-wrapper.properties`](../../gradle/wrapper/gradle-wrapper.properties) omits `distributionSha256Sum` for `gradle-9.9.2-bin.zip`, and `gradle-wrapper.jar` requires checksum verification against Gradle's published release (`validate_wrapper_checksum`, Medium standing advice).
2. **Configuration-Time Provider Evaluation (`High` — `avoid_provider_get_outside_task_action`)**: [`AndroidSdkConfig.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt) evaluates `providers.fileContents(...).asText.orNull` during configuration when called at the top level of [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts) and [`core/network/build.gradle.kts`](../../core/network/build.gradle.kts).
3. **Unpinned Build-Logic JDK Toolchain (`Medium` — `builds_should_be_reproducible`)**: [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts) uses `sourceCompatibility`/`targetCompatibility` without a `java { toolchain { languageVersion = ... } }` or `kotlin { jvmToolchain(21) }` block, tying `:convention` JAR compilation to local `JAVA_HOME`.
4. **Duplicate Coordinate Declaration (`Medium` — `avoid_duplicate_dependencies`)**: [`core/network/build.gradle.kts`](../../core/network/build.gradle.kts) declares both `api(libs.ktor.client.core)` and `implementation(libs.bundles.ktor.common)`, where `ktor-common` in [`libs.versions.toml`](../../gradle/libs.versions.toml) already contains `ktor-client-core`.
5. **Unfiltered Multi-Repository Resolution (`Medium` — `use_content_filtering`)**: [`settings.gradle.kts`](../../settings.gradle.kts) and [`build-logic/settings.gradle.kts`](../../build-logic/settings.gradle.kts) declare multiple repositories (`google()`, `mavenCentral()`, `gradlePluginPortal()`) without `content { }` or `exclusiveContent { }` blocks.
6. **Empty Intermediate Projects (`Medium` — `avoid_empty_projects`)**: [`settings.gradle.kts`](../../settings.gradle.kts) uses nested `include(":core:*")` and `include(":feature:*")` paths with no `core/build.gradle.kts` or `feature/build.gradle.kts`, synthesizing empty `:core` and `:feature` Gradle projects.
7. **Repeated Feature Build Configuration (`Medium` — `use_convention_plugins`)**: All six `:feature-*` build scripts duplicate the same plugin set (`imagefeed.kmp.library`, `kotlin.serialization`, `imagefeed.metro`), `commonMain` dependencies, and `commonTest` dependencies.
8. **Untested Custom Plugins (`Medium` — `test_custom_types_with_testkit`)**: `build-logic/convention` defines five custom `Plugin<Project>` classes with no `gradleTestKit()` dependency and no `GradleRunner` functional tests.

---

## 2. Options Evaluated

### A. Empty Intermediate Projects (`:core` / `:feature` Containers)
* **Option A (Selected): Flat Logical Project Names Mapped via `.projectDir`**
  * Replace nested includes in [`settings.gradle.kts`](../../settings.gradle.kts) with flat project names (`include(":core-model")`, `project(":core-model").projectDir = file("core/model")`, and similarly `:core-mvi`, `:core-network`, `:core-database`, `:feature-feed`, `:feature-details`, `:feature-favorites`, `:feature-search`, `:feature-collections`, `:feature-profile`), eliminating the empty `:core` and `:feature` synthetic projects while preserving the existing physical folder layout.
  * *Trade-off:* Updates `project(":...")` coordinates across module `build.gradle.kts` files, plus module path references in `wiki/`, `README.md`, and `.agents/skills/` (note: [`iosApp/project.yml`](../../iosApp/project.yml) only invokes `:shared:embedAndSignAppleFrameworkForXcode` and is unaffected).
* **Option B: Retain `:core:*` / `:feature:*` Nested Paths**
  * Keep hierarchical project paths as a deliberate grouping convention. Leaves `avoid_empty_projects` unresolved in future Gradle audits.

### B. Lazy `UNSPLASH_API_KEY` Wiring in `:core-network`
* **Option A (Selected): Replace `BuildKonfig` DSL with a `Provider`-Backed Task**
  * Replace `com.codingfeline.buildkonfig` in `:core-network` with a `@CacheableTask` Kotlin source generator task ([`GenerateBuildKonfigTask.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/GenerateBuildKonfigTask.kt)) in `build-logic` accepting `@get:Input abstract val unsplashApiKey: Property<String>` wired directly from `localPropertyProvider("unsplash.api.key")`.
  * *Benefit:* Eliminates the last configuration-time `.orNull` call (`avoid_provider_get_outside_task_action`) while keeping `local.properties` configuration-cache-tracked (`ADR-01`) and preserving the generated `com.example.imagefeed.core.network.BuildKonfig.UNSPLASH_API_KEY` API.
* **Option B: Keep `BuildKonfig` `buildConfigField(Type.STRING, ...)` with Isolated Eager Helper**
  * Only migrate `androidApp`'s `GOOGLE_MAPS_API_KEY` to `androidComponents.onVariants` (`MapProperty`) and leave `BuildKonfig` consuming a `String` at configuration time. Does not fully clear `avoid_provider_get_outside_task_action`.

---

## 3. Architecture & Workstreams

### Workstream A: Wrapper Checksums & Reproducible `build-logic` Toolchain
1. Verify `gradle/wrapper/gradle-wrapper.jar` against official Gradle `9.9.2` SHA-256 (`621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`).
2. Pin `distributionSha256Sum` (`971fcd7150ca4ba04852c0b2ca0d2d0ab9468e14b03473eab19528809914c76b`) for `gradle-9.9.2-bin.zip` in [`gradle/wrapper/gradle-wrapper.properties`](../../gradle/wrapper/gradle-wrapper.properties).
3. In [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts), pin `java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }` and `kotlin { jvmToolchain(21) }` so `:convention` compiles deterministically regardless of host `JAVA_HOME`, and add [`build-logic/gradle.properties`](../../build-logic/gradle.properties) for standalone `build-logic` runs.

### Workstream B: Lazy Provider Wiring for `local.properties`
1. In [`AndroidSdkConfig.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/AndroidSdkConfig.kt), replace `Project.readLocalProperty(key: String): String` with `Project.localPropertyProvider(key: String): Provider<String>`, chaining `providers.fileContents(isolated.rootProject.projectDirectory.file("local.properties")).asText.map { ... }.orElse("")`.
2. In [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts), register `ApplicationAndroidComponentsExtension.onVariants` to populate `variant.manifestPlaceholders.put("GOOGLE_MAPS_API_KEY", googleMapsApiKey)` lazily using `localPropertyProvider("google.maps.api.key")`.
3. In [`core/network/build.gradle.kts`](../../core/network/build.gradle.kts), wire `localPropertyProvider("unsplash.api.key")` lazily into [`GenerateBuildKonfigTask`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/GenerateBuildKonfigTask.kt) without calling `.get()` / `.orNull` during configuration.

### Workstream C: Dependency Hygiene & Repository Content Filtering
1. **Eliminate Duplicate Dependencies (`avoid_duplicate_dependencies`)**:
   * In [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml), remove `"ktor-client-core"` from `[bundles] ktor-common`, verify `:core-network` declares `api(libs.ktor.client.core)` once, and remove redundant `androidTestImplementation(platform(libs.androidx.compose.bom))` in [`androidApp/build.gradle.kts`](../../androidApp/build.gradle.kts).
2. **Repository Content Filtering (`use_content_filtering`)**:
   * In [`settings.gradle.kts`](../../settings.gradle.kts) and [`build-logic/settings.gradle.kts`](../../build-logic/settings.gradle.kts), add `content { }` filters to `google()` and `gradlePluginPortal()` repositories.
3. **Catalog Naming & Usage Consistency (`name_version_catalog_entries`, `use_version_catalogs`)**:
   * Normalize `ktor-client-contentNegotiation` → `ktor-client-content-negotiation` and `kotlin-coroutines-core` → `kotlinx-coroutines-core`, and move `kotlin-test-junit` into [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml).

### Workstream D: Convention Plugin Consolidation & Flat Project Structure
1. **Extract `imagefeed.kmp.feature` (`use_convention_plugins`)**:
   * Add [`KmpFeatureConventionPlugin.kt`](../../build-logic/convention/src/main/kotlin/com/example/imagefeed/buildlogic/KmpFeatureConventionPlugin.kt) (registered as `imagefeed.kmp.feature` and aliased in `gradle/libs.versions.toml`) and migrate all six feature modules (`collections`, `details`, `favorites`, `feed`, `profile`, `search`).
2. **Eliminate Empty `:core` & `:feature` Projects (`avoid_empty_projects`)**:
   * Apply **Options Evaluated §2.A Option A**: switch `settings.gradle.kts` to flat project names (`:core-model`, `:core-mvi`, `:core-network`, `:core-database`, `:feature-feed`, `:feature-details`, `:feature-favorites`, `:feature-search`, `:feature-collections`, `:feature-profile`) mapped via `.projectDir`, and update all `project(":...")` references (including `export(dependencies.project(":..."))` in [`shared/build.gradle.kts`](../../shared/build.gradle.kts)).

### Workstream E: Gradle TestKit Functional Suite for `build-logic`
1. Add `testImplementation(gradleTestKit())`, `testImplementation(kotlin("test"))`, and `useJUnitPlatform()` with `testPluginClasspath` attributes in [`build-logic/convention/build.gradle.kts`](../../build-logic/convention/build.gradle.kts).
2. Create [`ConventionPluginsTest.kt`](../../build-logic/convention/src/test/kotlin/com/example/imagefeed/buildlogic/ConventionPluginsTest.kt) covering all six registered convention plugins, configuration-cache reuse, and lazy `local.properties` resolution/fallback.

---

## 4. Constraints, Wiki & Skill Impact

* **Constraints & Invariants**:
  * Preserved `build-logic:convention` single-classloader contract (`compileOnly` dependencies in `build-logic`, `apply false` in root [`build.gradle.kts`](../../build.gradle.kts), zero `subprojects {}` blocks; `ADR-11`).
  * Preserved `org.gradle.unsafe.isolated-projects=true` unset in [`gradle.properties`](../../gradle.properties) until KSP `2.3.6` `nonSelfDeps` is fixed upstream ([`ISS-006`](../../wiki/issue-log.md#L29-L33), [`architecture-and-modules.md`](../../wiki/architecture-and-modules.md#L102)).
  * Preserved `ADR-01` (`local.properties` never committed; missing `local.properties` falls back cleanly to `""` without failing Gradle sync or CI builds).
* **Wiki Impact**:
  * Updated [`wiki/architecture-and-modules.md`](../../wiki/architecture-and-modules.md) §1 and §5 and [`README.md`](../../README.md) to reflect `imagefeed.kmp.feature`, lazy `localPropertyProvider`, `build-logic` TestKit verification, and flat project paths (`:core-*`, `:feature-*`).
* **Skill Impact**:
  * Updated [`.agents/skills/verification-and-linting/SKILL.md`](../../.agents/skills/verification-and-linting/SKILL.md), [`.agents/skills/kmp-architecture/SKILL.md`](../../.agents/skills/kmp-architecture/SKILL.md), and [`.agents/skills/kmp-testing/SKILL.md`](../../.agents/skills/kmp-testing/SKILL.md) to include `./gradlew -p build-logic :convention:ktlintCheck :convention:test` and flat `:core-*` / `:feature-*` coordinates.

---

## 5. Acceptance Criteria

- [x] `gradle/wrapper/gradle-wrapper.properties` includes the verified `distributionSha256Sum` for `gradle-9.9.2-bin.zip`, and `gradle-wrapper.jar` matches the trusted Gradle `9.9.2` distribution.
- [x] `build-logic/convention/build.gradle.kts` pins JDK 21 via `java { toolchain { ... } }` and `kotlin { jvmToolchain(21) }`.
- [x] Zero `.get()` / `.orNull` / `.isPresent` calls on Gradle `Provider` or `Property` instances occur outside task actions across `build-logic/` and all `*.gradle.kts` scripts (`GOOGLE_MAPS_API_KEY` and `UNSPLASH_API_KEY` remain configuration-cache safe and fall back to `""` when `local.properties` is absent).
- [x] `core/network/build.gradle.kts` declares `io.ktor:ktor-client-core` once (no duplicate `api` + `implementation` coordinate via `bundles.ktor.common`).
- [x] All multi-repository `repositories {}` blocks in `settings.gradle.kts` and `build-logic/settings.gradle.kts` declare `content { }` or `exclusiveContent { }` filters and resolve cleanly on a cold `--refresh-dependencies` run.
- [x] All six `:feature-*` modules consume the `imagefeed.kmp.feature` convention plugin without duplicated plugin or base dependency blocks.
- [x] `settings.gradle.kts` creates zero empty intermediate projects (no synthesized `:core` or `:feature` containers).
- [x] `build-logic/convention` includes a passing `GradleRunner` TestKit functional test suite covering all registered convention plugins (`./gradlew -p build-logic :convention:test`).
- [x] Re-running the `/gradle-best-practices` audit reports **0 High** and **0 actionable Medium** issues.

---

## 6. Verification Plan & Verification Record

### Verified
* **Wrapper & Checksums**: `shasum -a 256 gradle/wrapper/gradle-wrapper.jar` → `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`; `distributionSha256Sum` = `971fcd7150ca4ba04852c0b2ca0d2d0ab9468e14b03473eab19528809914c76b` (`gradle-9.9.2-bin.zip`).
* **Build-Logic Lint & TestKit Suite**: `./gradlew -p build-logic :convention:ktlintCheck :convention:test` → `BUILD SUCCESSFUL` (`4/4` tests passing in `ConventionPluginsTest`, configuration cache reused).
* **Cold Dependency Resolution & Configuration Cache**: `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :androidApp:assembleDebug --refresh-dependencies` + follow-up `./gradlew :androidApp:assembleDebug` → `BUILD SUCCESSFUL` (`Configuration cache entry reused.`).
* **Shared KMP, Android & Quality Gates (after final edit)**: `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew allTests :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin ktlintCheck detekt :shared:compileKotlinIosSimulatorArm64 :shared:compileKotlinMacosArm64` → `BUILD SUCCESSFUL` (`539` tasks).
* **Flat Project Tree & Warnings**: `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew projects` and `./gradlew :shared:compileKotlinIosSimulatorArm64 --warning-mode all` → flat `:core-*` / `:feature-*` project list with zero empty intermediate projects and zero script deprecation warnings.
* **Apple Platform Builds (after final edit)**: `xcodegen generate --spec iosApp/project.yml`, `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO`, and `xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO` → `** BUILD SUCCEEDED **` for both targets.
* **Catalog & BOM Resolution**: `:androidApp:dependencyInsight --configuration debugAndroidTestCompileClasspath --dependency androidx.compose.ui:ui-test-junit4` confirmed `1.13.0` resolves via inherited `implementation(platform(libs.androidx.compose.bom))`.

### Unverified / Gaps
* Android device instrumented tests (`:androidApp:connectedDebugAndroidTest`) and release R8 / Baseline Profile builds (`:androidApp:assembleRelease`) were not executed (build-infrastructure scope).
