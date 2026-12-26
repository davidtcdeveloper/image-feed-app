---
name: verification-and-linting
description: >-
  Run verification commands, compile checks, static analysis, and code formatters
  across Kotlin (shared/androidApp) and Swift (iosApp and the macOS target). Use when diagnosing
  build errors, verifying changes, checking warnings, or formatting code prior to commit.
---

# Verification, Tooling & Static Analysis

## 1. Host Environment & Worktree SDK Setup

- Build, test, and lint commands require unsandboxed host execution (`JDK`, Android SDK, `~/.gradle`, `xcrun`/`xcodebuild`/`simctl`).
- Git worktrees omit git-ignored `local.properties` (`sdk.dir`, `unsplash.api.key`, `google.maps.api.key`). Without `sdk.dir`, both `./gradlew` and `xcodebuild` (via `:shared:embedSwiftExportForXcode` in [`iosApp/project.yml`](../../../iosApp/project.yml)) fail unless `ANDROID_HOME` is exported (e.g., `ANDROID_HOME="$HOME/Library/Android/sdk"`) or `local.properties` is present.

## 2. Core Verification Commands

Prefer the auto-approvable [`scripts/verify.sh`](../../../scripts/verify.sh) entrypoint (`kotlin`, `swift`, `swift-export-audit`, `mcp-smoke [macos|ios-sim]`, `docs`):
- **Shared integration & unit tests** (`./gradlew allTests`, or `./gradlew :feature-<name>:allTests`, `./gradlew :shared:macosArm64Test`):
  ```bash
  ./scripts/verify.sh kotlin
  ```
- **Android debug build, unit tests & AndroidTest compilation**:
  ```bash
  ./gradlew :android-core-ui:testDebugUnitTest :android-core-ui:compileDebugAndroidTestKotlin :android-feature-details:testDebugUnitTest :android-feature-details:compileDebugAndroidTestKotlin :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:compileDebugAndroidTestKotlin
  ```
- **Kotlin/Native Apple compilation**:
  ```bash
  ./gradlew :shared:compileKotlinIosSimulatorArm64 :shared-widget:compileKotlinIosSimulatorArm64
  ./gradlew :shared:compileKotlinMacosArm64 :shared-widget:compileKotlinMacosArm64
  ```
- **iOS Simulator app build** (always regenerate XcodeGen project first):
  ```bash
  xcodegen generate --spec iosApp/project.yml && xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO
  ```
- **macOS app build** (shares `iosApp/iosApp` sources):
  ```bash
  xcodegen generate --spec iosApp/project.yml && xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' build CODE_SIGNING_ALLOWED=NO
  ```
- **Apple full verify (XcodeGen, SwiftFormat, strict SwiftLint, macOS + iOS tests)** & **Swift Export audit**:
  ```bash
  ./scripts/verify.sh swift
  ./scripts/verify.sh swift-export-audit
  ```
- **Apple MCP headless server smoke test**: `./scripts/verify.sh mcp-smoke macos` | `./scripts/verify.sh mcp-smoke ios-sim`
- **Docs, links & script syntax**: `./scripts/verify.sh docs`

## 3. Formatting & Static Analysis

- **Kotlin**: `./gradlew ktlintFormat` | `./gradlew ktlintCheck detekt detektMetadataCommonMain` | `./gradlew -p build-logic :convention:ktlintCheck :convention:test`
- **Swift**: `swiftformat .` | `swiftformat --lint iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests iosApp/WidgetExtension` | `swiftlint lint --strict iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests iosApp/WidgetExtension` (`.swiftformat` owns brace wrapping and trailing commas; `.swiftlint.yml` checks static rules).
- **Automated Guards**: [`config/detekt/detekt.yml`](../../../config/detekt/detekt.yml) and [`.swiftlint.yml`](../../../.swiftlint.yml) enforce banned APIs/imports (`ForbiddenImport`, `custom_rules`), while [`.agents/hooks.json`](../../../.agents/hooks.json), [`.claude/settings.json`](../../../.claude/settings.json), and [`.codex/hooks.json`](../../../.codex/hooks.json) enforce lifecycle guards (`SessionStart`, `PreToolUse`, `Stop`) via `scripts/hooks/*.ts`.

### Android Performance, Memory, ANR & R8 Audits
- **R8 Keep-Rule Analysis (`r8-analyzer`)**: On AGP 9.3+, run `./gradlew :androidApp:analyzeReleaseR8Config` (generates `androidApp/build/reports/r8/r8-config-analyzer-release.pb`) and invoke `r8-analyzer` when modifying [`androidApp/proguard-rules.pro`](../../../androidApp/proguard-rules.pro) or release minification; never disable R8 full mode (`android.enableR8.fullMode=false`).
- **Bitmap Memory Audits (`bitmap-memory-analyzer`)**: Invoke `bitmap-memory-analyzer` when changing Coil configuration, `onTrimMemory`, or image-heavy grids; API 34–37 delivers only `TRIM_MEMORY_UI_HIDDEN` (L20) and `TRIM_MEMORY_BACKGROUND` (L40), so place eviction there, never run synchronous disk I/O in `onTrimMemory`, and check for oversized decodes or `RGB_565` banding.
- **ANR & Runtime Profiling (`anr-audit-and-fix`, `android-profiler`)**: Invoke `anr-audit-and-fix` for static main-thread blocking audits (Room, Ktor, widget receivers) or ANR trace triage, and `android-profiler` for Perfetto trace recording/analysis (startup, jank/FrameTimeline, Java/native heap, LeakCanary).

## 4. Verification Policies & Hygiene

### Platform Build Policy
- Changes to `:core-*`, `:feature-*`, `shared/`, or `iosApp/` must pass **BOTH** `:androidApp:assembleDebug` and the iOS Simulator `xcodebuild`. Never assume Kotlin compilation guarantees Swift compilation.
- **Apple-specific changes** (`iosApp/**`, `appleMain`/`iosMain`/`macosMain`, or K/N target/framework Gradle config) must **also** pass the `macosApp` build. Changes confined to `commonMain` need only Android + iOS.
- **OS-Availability Fallbacks**: Compile-check `#unavailable(iOS 26.0)` / `#available` fallback paths against `deploymentTarget` (`18.0` iOS / `15.0` macOS), cover extracted state/layout logic with unit tests, and record missing legacy simulator runtimes (`iOS 18–25` / `macOS 15`) in the spec's `Unverified / Gaps`.
- **Cross-Entrypoint Smoke Matrix & `scripts/*.sh` Hygiene**: Changes to `:shared` or `iOSApp.swift` must run `./scripts/verify.sh mcp-smoke macos` alongside app builds; keep `scripts/*.sh` passing `bash -n`, filtering `simctl` to `com.apple.CoreSimulator.SimRuntime.iOS-*`, picking newest `Debug`/`Release` binaries by mtime, and using thin XcodeGen wrappers (`scripts/xcode-embed-swift-export.sh`).

### Zero Compiler Warning Policy
Monitor and fix all compiler warnings and deprecations immediately after significant changes across Kotlin/Native, Android, `iosApp`, and `macosApp`.

### Apple Tooling & XcodeGen Synchronization
1. Apply target, source, dependency, or script changes to both `iosApp` and `macosApp` in [`iosApp/project.yml`](../../../iosApp/project.yml).
2. Keep `iosApp/project.yml` synchronized with `project.pbxproj` and route Xcode pre-build Swift Export invocations through [`scripts/xcode-embed-swift-export.sh`](../../../scripts/xcode-embed-swift-export.sh).
3. Always run `xcodegen generate --spec iosApp/project.yml` before `xcodebuild` or Xcode MCP tools (switch scheme to `macosApp` for macOS MCP checks).

### Dependency & Version Catalog Rules
- Declare dependencies in `gradle/libs.versions.toml` rather than ad-hoc module versions; update catalog, module scripts, and specs together.
- Preserve `BuildKonfig` / `local.properties` for API keys; never commit secrets.

### Pre-Commit Checklist
1. Pass required platform builds with zero warnings plus Kotlin and Swift linters.
2. Complete the spec Definition of Done in [`specs/README.md`](../../../specs/README.md) (update `wiki/*.md` for system/UI state; update skills **only** for new reusable rules or commands, never per-screen/fix logs).
3. Remove temporary `.agents/` scratch files and stage only targeted files.
