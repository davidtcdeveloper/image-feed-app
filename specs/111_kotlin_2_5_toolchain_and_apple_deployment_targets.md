# 111 — Kotlin `2.5.0+` Toolchain & Apple Deployment Target Baseline (`18.0`/`15.0`)

* **Status:** Approved
* **Parent Research:** [`swift_export_migration_plan.md`](researches/swift_export_migration_plan.md)
* **Wave:** 1 (parallel with 108)
* **Depends On:** None
* **Disjoint Ownership:** `gradle/libs.versions.toml`, `iosApp/project.yml` *(deployment targets `18.0`/`15.0` only)*, `iosApp/iosApp.xcodeproj/project.pbxproj` *(regenerated)*

## Overview / Problem
Kotlin Swift Export requires Kotlin `2.5.0+`, Xcode `16+` (already satisfied locally by Xcode `27.2`), iOS `18.0+`, and macOS `15.0+`. Currently [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) pins Kotlin `2.4.21` and [`iosApp/project.yml`](../iosApp/project.yml) pins iOS `17.0` and macOS `14.0`. Upgrading the toolchain and Apple deployment targets in an isolated Wave 1 baseline (before flipping `kotlin.experimental.swift-export.enabled=true`) ensures compiler plugins (`metro`, `ksp`, `room`, `detekt`, `agp`) and all 7 Apple targets pass cleanly on Kotlin `2.5.0+`.

## Architecture / Workstreams
1. **Gradle Version Catalog Upgrade (`gradle/libs.versions.toml`)**:
   * Bump `kotlin` from `2.4.21` to the latest stable `2.5.0+` release.
   * Verify and align `metro`, `ksp`, `room`, `coroutines`, `serialization`, `agp`, and `detekt` versions for full Kotlin `2.5.0+` compatibility.
   * Resolve any new Kotlin `2.5.0+` compiler/deprecation warnings across `build-logic`, `:core:*`, `:feature:*`, `:shared`, `:shared-widget`, and `:androidApp` without modifying ObjC framework exports yet.
2. **Apple Deployment Target Baseline (`iosApp/project.yml`)**:
   * Raise iOS deployment target from `"17.0"` to `"18.0"` for `iosApp`, `iosAppTests`, `iosAppUITests`, and `iosAppWidgetExtension`.
   * Raise macOS deployment target from `"14.0"` to `"15.0"` for `macosApp`, `macosAppTests`, and `macosAppWidgetExtension`.
   * Regenerate the Xcode project via `./scripts/ui-snapshot.sh xcodegen` (without modifying `preBuildScripts` yet).

## Target Files
* `gradle/libs.versions.toml`
* `iosApp/project.yml` *(deployment target lines only)*
* `iosApp/iosApp.xcodeproj/project.pbxproj` *(regenerated via `xcodegen`)*

## Wiki Impact
None (Swift Export architecture & tooling docs are updated in Wave 4 / Spec `114` once migration completes).

## Skill Impact
None.

## Acceptance Criteria
- [ ] `gradle/libs.versions.toml` uses Kotlin `2.5.0+` with all Gradle plugins (`metro`, `ksp`, `room`, `agp`, `detekt`, `ktlint`) resolving cleanly.
- [ ] All 7 Apple targets in `iosApp/project.yml` target iOS `18.0` / macOS `15.0` and `xcodegen` succeeds.
- [ ] `./gradlew check` and `./gradlew -p build-logic :convention:test` pass with zero compiler or linter warnings.
- [ ] `xcodebuild` build & unit tests pass for both `iosApp` (with `iosAppWidgetExtension`) and `macosApp` (with `macosAppWidgetExtension`) on the ObjC baseline.

## Verification Plan
* **Gradle & Convention Tests**: `./gradlew check` and `./gradlew -p build-logic :convention:test`.
* **Apple Builds & Tests**: `./scripts/ui-snapshot.sh xcodegen`, then `xcodebuild` build and test for `iosApp` and `macosApp`.
