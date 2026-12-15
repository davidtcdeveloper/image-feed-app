# 117 — Apple iOS 18 / macOS 15 Availability & Dead Code Cleanup

* **Status:** Implemented (Final)
* **Related Archived Research:** [`swift_export_migration_plan.md`](../researches/archive/swift_export_migration_plan.md) *(Follow-up to Spec [`111`](111_kotlin_2_5_toolchain_and_apple_deployment_targets.md))*
* **Wave:** 1 *(parallel with `115`, `116`)*
* **Depends On:** None
* **Disjoint Ownership:** `iosApp/iosApp/App/iOSApp.swift`, `iosApp/iosApp/Navigation/**`, `iosApp/iosApp/DesignSystem/{PhotoGridCard,FeedScrollTracking,AdaptiveLayoutHelper,PhotoMasonryGrid}.swift`, `iosApp/iosApp/Features/{Favorites/FavoritesView,Details/PhotoDetailsView,Details/PhotoInspectorView,Search/SearchView,Feed/PhotosFeedView,Collections/CollectionDetailView}.swift`

## Overview / Problem
Spec `111` raised deployment targets across all 7 Apple targets to `iOS 18.0` and `macOS 15.0`, making 22+ availability checks and fallback paths permanently unreachable or redundant:
* `LegacyHeroOverlayModifier.swift` (`#unavailable(iOS 18.0)`) is 100% dead code, alongside `#unavailable(iOS 18.0)` branches and `selectedPhotoForHero` state in `TabShells.swift`, `FavoritesView.swift`, and `PhotosFeedView.swift`.
* `iOSApp.swift` keeps an obsolete `IOSAppModern` (`@available(macOS 15.0, *)`) vs `IOSApp` runtime split and unused `import CoreModel` / `import Shared`.
* Redundant `#available(iOS 18.0, ...)` / `#available(macOS 15.0, ...)` guards remain in 10 DesignSystem, Navigation, and Feature views (`PhotoGridCard`, `FeedScrollTracking`, `AdaptiveLayoutHelper`, `PhotoMasonryGrid`, `PhotoDetailsView`, `PhotoInspectorView`, `SearchView`, `CollectionDetailView`, `TabShells`, `AppNavigationDestinations`), and `PlatformNavigationShell.swift:183` still cites `introduced: 17.0`.

## Options Evaluated
| Option | Approach | Verdict |
| :--- | :--- | :---: |
| **A. Unwrap `iOS 18` / `macOS 15` guards & preserve `26.0` Glass guards** | Delete dead iOS 17/macOS 14 fallbacks, merge `IOSAppModern` into `IOSApp`, keep all `#available(iOS 26.0, *)` / `#available(macOS 26.0, *)` checks | **Selected** |
| **B. Keep legacy `#unavailable(iOS 18.0)` fallbacks** | Leave unreachable branches in place | Rejected *(violates `AGENTS.md` dead-code policy)* |

## Architecture / Workstreams
1. **Delete Dead iOS 17 Legacy Hero Fallback**:
   * Remove `iosApp/iosApp/Navigation/LegacyHeroOverlayModifier.swift`.
   * Remove `#unavailable(iOS 18.0)` branches and obsolete `selectedPhotoForHero` state/callbacks from `TabShells.swift`, `FavoritesView.swift`, and `PhotosFeedView.swift`.
2. **Simplify `iOSApp.swift`**:
   * Collapse `IOSAppModern` into `IOSApp` (applying `.defaultLaunchBehavior(.suppressed)` directly under `#if os(macOS)`) and delete the `if #available(macOS 15.0, *)` dispatch in `AppleAppEntryPoint.main()`.
   * Remove unused `import CoreModel` and `import Shared`.
3. **Unwrap Redundant `iOS 18.0` / `macOS 15.0` Availability Guards**:
   * Remove redundant `#available(iOS 18.0, ...)` / `#available(macOS 15.0, ...)` wrappers across `PhotoGridCard.swift`, `FeedScrollTracking.swift`, `AdaptiveLayoutHelper.swift`, `PhotoMasonryGrid.swift`, `PhotoDetailsView.swift`, `PhotoInspectorView.swift`, `SearchView.swift`, `CollectionDetailView.swift`, `TabShells.swift`, and `AppNavigationDestinations.swift`.
   * Update `PlatformNavigationShell.swift` `@available(iOS, introduced: 18.0, deprecated: 26.0, ...)` annotation.
   * **Keep** every `#available(iOS 26.0, *)` / `#available(macOS 26.0, *)` Liquid Glass check untouched.
4. **Regenerate Xcode Project**:
   * Run `./scripts/ui-snapshot.sh xcodegen` after removing `LegacyHeroOverlayModifier.swift`.

## Target Files
* [`iosApp/iosApp/App/iOSApp.swift`](../../iosApp/iosApp/App/iOSApp.swift)
* [`iosApp/iosApp/Navigation/LegacyHeroOverlayModifier.swift`](../../iosApp/iosApp/Navigation/LegacyHeroOverlayModifier.swift) *(deleted)*
* [`iosApp/iosApp/Navigation/TabShells.swift`](../../iosApp/iosApp/Navigation/TabShells.swift)
* [`iosApp/iosApp/Navigation/PlatformNavigationShell.swift`](../../iosApp/iosApp/Navigation/PlatformNavigationShell.swift)
* [`iosApp/iosApp/Navigation/AppNavigationDestinations.swift`](../../iosApp/iosApp/Navigation/AppNavigationDestinations.swift)
* [`iosApp/iosApp/DesignSystem/PhotoGridCard.swift`](../../iosApp/iosApp/DesignSystem/PhotoGridCard.swift)
* [`iosApp/iosApp/DesignSystem/FeedScrollTracking.swift`](../../iosApp/iosApp/DesignSystem/FeedScrollTracking.swift)
* [`iosApp/iosApp/DesignSystem/AdaptiveLayoutHelper.swift`](../../iosApp/iosApp/DesignSystem/AdaptiveLayoutHelper.swift)
* [`iosApp/iosApp/DesignSystem/PhotoMasonryGrid.swift`](../../iosApp/iosApp/DesignSystem/PhotoMasonryGrid.swift)
* [`iosApp/iosApp/Features/Favorites/FavoritesView.swift`](../../iosApp/iosApp/Features/Favorites/FavoritesView.swift)
* [`iosApp/iosApp/Features/Details/PhotoDetailsView.swift`](../../iosApp/iosApp/Features/Details/PhotoDetailsView.swift)
* [`iosApp/iosApp/Features/Details/PhotoInspectorView.swift`](../../iosApp/iosApp/Features/Details/PhotoInspectorView.swift)
* [`iosApp/iosApp/Features/Search/SearchView.swift`](../../iosApp/iosApp/Features/Search/SearchView.swift)
* [`iosApp/iosApp/Features/Feed/PhotosFeedView.swift`](../../iosApp/iosApp/Features/Feed/PhotosFeedView.swift)
* [`iosApp/iosApp/Features/Collections/CollectionDetailView.swift`](../../iosApp/iosApp/Features/Collections/CollectionDetailView.swift)

## Wiki Impact
None *(deferred to Spec `121`)*.

## Skill Impact
None *(deferred to Spec `121`)*.

## Acceptance Criteria
- [x] `LegacyHeroOverlayModifier.swift` is deleted and `iosApp.xcodeproj` is regenerated via XcodeGen without stale file references.
- [x] Zero `#available` / `#unavailable` checks for `iOS 18.0` or `macOS 15.0` remain in `iosApp/iosApp/`, while all `iOS 26.0` / `macOS 26.0` checks remain intact.
- [x] `IOSAppModern` is merged cleanly into `IOSApp` and unused imports in `iOSApp.swift` are removed.
- [x] Both `iosApp` and `macosApp` build and pass unit tests, `swiftformat`, `swiftlint`, and Before/After UI visual review (`macos-mode-a` and `ios-mode-a`).

## Verification Plan
* **XcodeGen & Builds/Tests:** `./scripts/ui-snapshot.sh xcodegen` followed by `xcodebuild` build & test for `iosApp` and `macosApp`.
* **Lint & Format:** `swiftformat --lint iosApp/iosApp iosApp/iosAppTests` and `swiftlint lint iosApp/iosApp iosApp/iosAppTests`.
* **UI Visual Review:** Before/After snapshots via `./scripts/ui-snapshot.sh macos-mode-a` and `./scripts/ui-snapshot.sh ios-mode-a`.

## Verification Record
* **Verified:**
  * `grep -rn "18\.0\|15\.0\|IOSAppModern\|selectedPhotoForHero\|LegacyHero" iosApp/iosApp/` — only `PlatformNavigationShell.swift:183` (`@available(iOS, introduced: 18.0, deprecated: 26.0, ...)`) remains.
  * `grep -rn "26\.0" iosApp/iosApp/ | wc -l` — `16` OS `26.0` Liquid Glass checks preserved intact.
  * `./scripts/ui-snapshot.sh xcodegen` — regenerated `iosApp/iosApp.xcodeproj/project.pbxproj` cleanly.
  * `swiftformat --lint iosApp/iosApp iosApp/iosAppTests` — `0/50 files require formatting.`
  * `swiftlint lint iosApp/iosApp iosApp/iosAppTests` — `0 serious in 50 files`.
  * `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme macosApp -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData -only-testing:macosAppTests CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **` (`44` tests, `0` failures).
  * `xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination "platform=iOS Simulator,id=DB501613-5A69-4DAA-986E-6B9A3B779A9A" -derivedDataPath build/DerivedData -only-testing:iosAppTests CODE_SIGNING_ALLOWED=NO` — `** TEST SUCCEEDED **` (`44` tests, `0` failures).
  * Before/After Mode A UI visual review (`./scripts/ui-snapshot.sh macos-mode-a` and `./scripts/ui-snapshot.sh ios-mode-a` on `DB501613-5A69-4DAA-986E-6B9A3B779A9A`) — `** TEST SUCCEEDED **` (`2` tests each); inspected `ios_photos_feed_compact_light.png` & `macos_photos_feed_light.png` Before/After PNGs (non-blank, identical rendering).
* **Unverified / Gaps:**
  * `swiftlint` reported `35` pre-existing warnings in untouched/pre-existing lines (`0` serious violations).
