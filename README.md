> **Highly Agentic Engineering Project:** This repository is a proof of concept exploring end-to-end **agentic software development** for Kotlin Multiplatform (Android, iOS, and macOS). Research, specification authoring, isolated worktree execution, cross-platform build/visual verification, and knowledge evolution are orchestrated through portable, vendor-neutral agent rules ([`AGENTS.md`](AGENTS.md)), modular skills ([`.agents/skills/`](.agents/skills)), a living wiki ([`wiki/README.md`](wiki/README.md)), and structured specs ([`specs/README.md`](specs/README.md)). See [Agentic Development Lifecycle](#-agentic-development-lifecycle) below.

# Unsplash Image Feed App (Kotlin Multiplatform)

A modern, fluid, and high-performance Kotlin Multiplatform (KMP) application utilizing the public Unsplash API to deliver a rich, responsive photo discovery experience on Android, iOS, and macOS.

---

## 📱 Project Overview

The Unsplash Image Feed App demonstrates clean, scalable multiplatform engineering by uniting a shared Kotlin Multiplatform business and presentation core with native platform UI toolkits:
* **Android**: Jetpack Compose powered by modern Material 3 design tokens, dynamic color tonal palettes, and Jetpack Navigation 3.
* **iOS**: SwiftUI (iOS 17+) featuring a frosted glass design system (`GlassTheme`), translucent chrome, interactive detented sheets, and sensory haptic feedback.
* **macOS**: Native desktop target compiling via XcodeGen with a multi-column `NavigationSplitView` sidebar, responsive grid scaling, and desktop keyboard shortcuts.

The application adheres strictly to the Unsplash API developer guidelines (hotlinking, attribution, ixid retention, download tracking) and implements a rich photo discovery experience across mobile, tablet, foldable, and desktop form factors.

---

## ✨ Features Overview

The application delivers a rich set of capabilities across six major screen destinations:

### 1. 📸 Photo Discovery & Topics Feed
* **Editorial & Topic Feeds**: Toggle between general editorial curation and specialized topic categories (e.g. Wallpapers, Nature, 3D Renders, Travel, Architecture) via an interactive horizontal pill selector.
* **Responsive Multi-Column Grids**: Dynamic column distribution that seamlessly adapts across mobile phones, foldable postures, tablets, and widescreen desktop windows.
* **BlurHash Placeholders**: Instant image decode placeholders computed from Unsplash BlurHash strings for seamless, zero-flash image load transitions.
* **Dynamic CDN Optimization**: Requests images appended with calculated container widths (`&w=`, `&q=80`, `&auto=format`), minimizing bandwidth and device RAM usage.
* **Shake-to-Shuffle**: Shake physical devices (accelerometer detector) or trigger the shuffle shortcut (⌘S / toolbar button) to discover a curated random photo.
* **Infinite Pagination & Pull-to-Refresh**: Seamless pre-fetching before reaching the bottom of the feed, paired with native pull-to-refresh mechanics on both platforms.

### 2. 🔍 Unified Multi-Facet Search
* **Real-Time Debounced Queries**: Responsive search input with debounced typing to prevent excessive API calls.
* **Tri-Facet Category Tabs**: Instant segmentation across **Photos**, **Collections**, and **Users**.
* **Filter Sheets**: Fine-tune queries with configurable sheet controls for image orientation (All, Landscape, Portrait, Squarish), primary color palette, and sort order (Relevant, Latest).
* **Clickable Tag Navigation**: Tapping any keyword tag on a photo detail view launches search with the selected query pre-filled.

### 3. 🖼️ Photo Details, EXIF & Map Inspection
* **Full-Canvas Image View & Zoom**: Pinch-to-zoom (1.0x to 4.0x) with pan gestures and double-tap zoom toggle.
* **Interactive Frosted Glass Inspector Sheet (iOS)**: Non-modal interactive detented bottom sheet (`.presentationDetents([.fraction(0.35), .fraction(0.70), .large])`) with background interaction enabling simultaneous photo inspection and metadata browsing.
* **Responsive Dual-Pane Layout (Android)**: Side-by-side photo canvas and metadata inspector deck on wide screens, tablets, and book-posture foldables (with hinge crease avoidance).
* **Inline Geolocation with Google Maps (Android)**: Visualizes image capture coordinates on an inline Google Map with custom dark-mode styling.
* **Comprehensive EXIF Specs**: Detailed camera data including Make, Model, Lens, Aperture ($f$-stop), Shutter Speed, ISO, and focal dimensions.
* **Popularity Metrics & Tracking**: Photo view counts, download numbers, like counts, and compliant Unsplash download tracking triggers.

### 4. 📁 Curated Collections
* **Mosaic Composite Cards**: Rich 3-photo preview mosaics displaying collection cover imagery, titles, photo counts, and curator attribution.
* **Collection Detail View**: Dedicated infinite photo stream for any selected collection.
* **Related Collections Carousel**: Discover contextually related photo albums at the bottom of the collection detail view.

### 5. 👤 Photographer Profiles & Analytics
* **Public Photographer Portfolio**: Profile header with avatar, bio, location, and social links.
* **Segmented Feeds**: Browse a creator's work partitioned into **Photos** (uploads), **Likes**, and curated **Collections**.
* **Interactive Trend Charts**: Dual timeline charts tracking historical Views and Downloads with touch-drag scrubbing tooltips.

### 6. 🎨 Cross-Platform Design Systems & Sensory UX
* **Android Material 3**: Full M3 tonal palettes, dynamic color support (Android 12+), semantic surface containers (`surfaceContainerLowest` through `surfaceContainerHighest`), `M3 SearchBar`, `PullToRefreshBox`, and predictive back navigation.
* **iOS Glassmorphism**: `GlassTheme` material system with `.ultraThinMaterial`, floating glass category capsules, floating glass attribution chips, iOS 17 `.scrollTransition` scale/opacity dynamics, and declarative `.sensoryFeedback`.
* **Fluid Motion & Shared Transitions**: Hero transitions via `matchedGeometryEffect` (iOS) and `SharedTransitionLayout` (Android), staggered grid entrance animations, and springy press-scale feedback.

---

## 🗺️ Screen Navigation Architecture

The app uses a unified, cross-linked navigation model where users can navigate smoothly from any entity (photo, collection, curator, tag) to its associated screens.

### Navigation Hierarchy Diagram

```mermaid
flowchart TD
    %% Root Navigation Shells
    subgraph RootShells["Root Navigation Shells"]
        direction TB
        AndroidShell["Android: Jetpack Navigation 3\n(NavigationRail ≥ 600dp | NavigationBar < 600dp)"]
        iOSShell["iOS: Liquid Glass TabView (iOS 26+) / FloatingTabCapsule (17–25)\n(Photos | Collections | Favorites | Search)"]
        MacOSShell["macOS: NavigationSplitView\n(Photos | Collections | Favorites | Search)"]
    end

    %% Primary Screens
    subgraph PrimaryScreens["Primary Screen Destinations"]
        FeedScreen["📸 Photos Feed Screen\n- Editorial & Topic Feeds\n- Floating Glass Category Strip\n- Shake to Randomize"]
        CollectionsScreen["📁 Collections Feed Screen\n- Curated Mosaic Cards\n- Infinite Collection Grid"]
        FavoritesScreen["🔖 Favorites Screen\n- Local Room Bookmarks\n- Context Menu Removal"]
        SearchScreen["🔍 Search Screen\n- Tri-Facet: Photos | Collections | Users\n- Filter Sheets & Live Debounce"]
    end

    %% Detail Screens
    subgraph DetailScreens["Detail Screen Destinations"]
        PhotoDetails["🖼️ Photo Details Screen\n- Full Canvas Pinch Zoom (1x-4x)\n- Frosted Glass Detented Sheet (iOS)\n- Dual-Pane & Inline Google Maps (Android)\n- EXIF, Stats & Download Tracking"]
        CollectionDetails["📂 Collection Details Screen\n- Collection Cover & Curator Header\n- Infinite Photo Grid\n- Related Collections Carousel"]
        UserProfile["👤 User Profile Screen\n- Bio & Social Links\n- Drag-Scrubbing Views & Downloads Charts\n- Segmented: Photos | Likes | Collections"]
    end

    %% Root Navigation Links
    RootShells -->|"Tab / Rail / Sidebar"| FeedScreen
    RootShells -->|"Tab / Rail / Sidebar"| CollectionsScreen
    RootShells -->|"Tab / Rail / Sidebar"| FavoritesScreen
    RootShells -->|"Tab / Rail / Sidebar (or ⌘F)"| SearchScreen

    %% Photos Feed Transitions
    FeedScreen -->|"Tap Photo Card\n(Hero Transition)"| PhotoDetails
    FeedScreen -->|"Tap Photographer\nAttribution Capsule"| UserProfile
    FeedScreen -->|"Shake Device / Shuffle\n(or ⌘S)"| PhotoDetails

    %% Collections Feed Transitions
    CollectionsScreen -->|"Tap Collection Card"| CollectionDetails
    CollectionsScreen -->|"Tap Search Icon"| SearchScreen

    %% Favorites Transitions
    FavoritesScreen -->|"Tap Photo Card"| PhotoDetails
    FavoritesScreen -->|"Tap Photographer\nAttribution Capsule"| UserProfile

    %% Photo Details Transitions
    PhotoDetails -->|"Tap Photographer\nProfile Header"| UserProfile
    PhotoDetails -->|"Tap Keyword / Tag Chip\n(Pre-populates Query)"| SearchScreen

    %% Collection Details Transitions
    CollectionDetails -->|"Tap Photo Card"| PhotoDetails
    CollectionDetails -->|"Tap Related Collection"| CollectionDetails

    %% User Profile Transitions
    UserProfile -->|"Tap Photo\n(Photos / Likes Tab)"| PhotoDetails
    UserProfile -->|"Tap Collection\n(Collections Tab)"| CollectionDetails

    %% Search Transitions
    SearchScreen -->|"Tap Photo Result"| PhotoDetails
    SearchScreen -->|"Tap Collection Result"| CollectionDetails
    SearchScreen -->|"Tap User Result"| UserProfile
```

### Navigation Architecture Details

* **Android Navigation 3 (`NavBackStack` + `NavDisplay`)**:
  * Type-safe, sealed route hierarchy: `AppRoute.Feed`, `AppRoute.Collections`, `AppRoute.CollectionDetails(collectionId)`, `AppRoute.Search(query)`, `AppRoute.PhotoDetails(photoId)`, `AppRoute.UserProfile(username)`.
  * Responsive navigation container: Start-docked `NavigationRail` with quick-shuffle access on Medium/Expanded displays ($\ge 600\text{dp}$), switching to a bottom `NavigationBar` on compact screens (< 600dp).
  * Smooth entry transitions wrapped in `SharedTransitionLayout` for hero photo expansion.
* **iOS & macOS SwiftUI Navigation (`NavigationStack`)**:
  * Typed path back stacks using `FeedPathItem`, `CollectionPathItem`, `SearchPathItem`, and `FavoritesPathItem` structs (`type`: photo, user, collection, search).
  * 4-destination parity (`Photos`, `Collections`, `Favorites`, `Search`): native Liquid Glass `TabView` with `.tabBarMinimizeBehavior(.onScrollDown)` and `Tab(role: .search)` on iOS 26+, falling back to `FloatingTabCapsule` on iOS 17–25 via `PlatformNavigationShell`.
  * Native `NavigationSplitView` master-detail sidebar layout on macOS (`Photos`, `Collections`, `Favorites`, `Search`) with window-level `⌘F` focus routing.
  * Interactive hero card zoom transitions powered by `matchedGeometryEffect`.

---

## 🏗️ Technical Architecture

The codebase follows the **Shared MVI / Unidirectional Data Flow (UDF) Pattern**, maximizing cross-platform code reuse while retaining completely native rendering and scrolling performance. For canonical module topology, DI graph, and lifecycle contracts, see [Architecture & Modules](wiki/architecture-and-modules.md).

* **Foundational Core (`:core:model`, `:core:mvi`, `:core:network`, `:core:database`)**: Shared `@Serializable` domain entities, `MviViewModel`/`UiState`/`UiIntent`/`UiEffect` contracts, Ktor 3.6 networking (`Darwin` / `OkHttp`), `BuildKonfig` credential injection, and Room KMP + `sqlite-bundled` local persistence (`FavoritesRepository`).
* **Vertical Feature Modules (`:feature:feed`, `:feature:details`, `:feature:favorites`, `:feature:search`, `:feature:collections`, `:feature:profile`)**: Self-contained vertical slices owning their ViewModels, repositories, API clients, and `commonTest` suites.
* **Umbrella Assembly (`:shared`)**: Aggregates the compile-time **Metro** (`dev.zacsweers.metro`) `@DependencyGraph` and links the static Apple framework (`baseName = "shared"`), selectively exporting `:core:model`, `:core:mvi`, and `:feature:*` while keeping `:core:network` and `:core:database` `implementation`-scoped.
* **`androidApp`**: Pure Jetpack Compose UI shell with Navigation 3, Coil 3.6 image pipeline, Google Maps Compose, and Material 3 design tokens.
* **`iosApp` / `macosApp`**: Pure SwiftUI shell observing shared Kotlin flows into Swift `@Observable` view models, supporting iOS 17+ and macOS 14+ targets.

### 📦 Modularization Architecture

The codebase uses **Vertical Feature Modules with an Umbrella Framework** (**Option B: Vertical Feature Ownership**), completed across Specs 46–49 from the architectural research evaluation ([`specs/researches/archive/modularization_evaluation.md`](specs/researches/archive/modularization_evaluation.md)) and expanded with `:core:database` and `:feature:favorites` in [Spec 76](specs/archive/76_local_favorites_sqlite_storage_and_screen.md):

```mermaid
graph TD
    subgraph Platform["Platform UI Shells"]
        Android["androidApp (Compose + Nav 3)"]
        Apple["iosApp / macosApp (SwiftUI)"]
    end

    subgraph Assembly["Assembly & Umbrella"]
        Umbrella[":shared (Umbrella Framework & Metro Graph)"]
    end

    subgraph Features["Vertical Feature Modules (VM + Repo + Client)"]
        FeatFeed[":feature:feed"]
        FeatDetails[":feature:details"]
        FeatFavorites[":feature:favorites"]
        FeatSearch[":feature:search"]
        FeatCollections[":feature:collections"]
        FeatProfile[":feature:profile"]
    end

    subgraph Core["Foundational Core Modules"]
        CoreDatabase[":core:database (Room KMP, BundledSQLiteDriver, FavoritesRepository)"]
        CoreNetwork[":core:network (Ktor Engine, PhotoDownloadTracker, CollectionsExt)"]
        CoreModel[":core:model (Entities & DTOs)"]
        CoreMvi[":core:mvi (MviViewModel, UiState, UiIntent, UiEffect)"]
    end

    Android --> Umbrella
    Apple --> Umbrella
    Umbrella --> FeatFeed
    Umbrella --> FeatDetails
    Umbrella --> FeatFavorites
    Umbrella --> FeatSearch
    Umbrella --> FeatCollections
    Umbrella --> FeatProfile

    FeatFeed --> CoreNetwork
    FeatFeed --> CoreMvi
    FeatFeed --> CoreModel
    FeatDetails --> CoreDatabase
    FeatDetails --> CoreNetwork
    FeatDetails --> CoreMvi
    FeatDetails --> CoreModel
    FeatFavorites --> CoreDatabase
    FeatFavorites --> CoreMvi
    FeatFavorites --> CoreModel
    FeatSearch --> CoreNetwork
    FeatSearch --> CoreMvi
    FeatSearch --> CoreModel
    FeatCollections --> CoreNetwork
    FeatCollections --> CoreMvi
    FeatCollections --> CoreModel
    FeatProfile --> CoreNetwork
    FeatProfile --> CoreMvi
    FeatProfile --> CoreModel

    CoreDatabase --> CoreModel
    CoreNetwork --> CoreModel
```

The original modularization migration was partitioned into four phased specifications (archived as final historical records):
1. **Phase 1: Foundation & Core Extraction** ([Spec 46](specs/archive/46_modularization_foundation_core_extraction.md)): Extract `:core:model`, `:core:mvi`, and `:core:network` (with `PhotoDownloadTracker` and `CollectionsExt`), eliminating centralized `:core:data`.
2. **Phase 2: Pilot Feature Migration** ([Spec 47](specs/archive/47_modularization_pilot_feature_details.md)): Migrate Photo Details (`:feature:details`) to vertically own `PhotoDetailsRepository`, `PhotoDetailsApiClient`, and `PhotoStats`, validating multi-module Metro assisted injection and Apple framework linking.
3. **Phase 3: Remaining Feature Extractions** ([Spec 48](specs/archive/48_modularization_remaining_features_extraction.md)): Extract `:feature:feed`, `:feature:search`, `:feature:collections`, and `:feature:profile` to vertically own their repositories, clients, fakes, and models (`UserStats`), completely retiring the legacy monolithic `UnsplashRepository`.
4. **Phase 4: Umbrella Framework & Linking Optimization** ([Spec 49](specs/archive/49_modularization_umbrella_and_linking_optimization.md)): Configure selective binary export to minimize Objective-C bridging stubs, leverage `internal` visibility linking benefits, optimize Gradle build caching, and tune CI execution matrices.

---

## 🔑 API Keys & Configuration

To comply with security best practices, the application loads API credentials from local, git-ignored configuration files at compile time.

### 1. Unsplash API Client Access Key
1. Create a `local.properties` file in the root directory (if not already present):
   ```bash
   touch local.properties
   ```
2. Add your Unsplash Access Key:
   ```properties
   unsplash.api.key=YOUR_UNSPLASH_ACCESS_KEY_HERE
   ```
   `BuildKonfig` automatically injects this property into the shared module during compilation (`BuildKonfig.UNSPLASH_API_KEY`).

### 2. Google Maps API Key (Android Geolocation)
To render inline Google Maps in Android's Photo Details screen:
1. Append your Google Maps SDK key to `local.properties`:
   ```properties
   google.maps.api.key=YOUR_GOOGLE_MAPS_API_KEY_HERE
   ```
   Gradle injects this key into the Android Manifest placeholders at build time.

---

## 🤖 Agentic Development Lifecycle

This project is built as a **highly agentic codebase**: AI coding agents collaborate across the full engineering loop under explicit human approval gates, isolated git worktrees, automated cross-platform build and visual checks, and a portable, vendor-neutral knowledge system (no tool or vendor lock-in).

```mermaid
flowchart LR
    R["1. Research (Optional)\n(Author / Reconcile External Drafts)"] -. "Decompose" .-> A["2. Spec Author (Entry Point)\n(Size & Collision-Safe ID)"]
    A --> E["3. Spec Execute\n(Worktree + Drift Check + Build/Visual Gates)"]
    E --> C["4. Spec Complete\n(Archive + Wiki Sync + Cleanup)"]
    C --> W["Living Wiki & Immutable Archives"]
    C -. "Systemic Friction" .-> I["Issue Log Capture"]
    I -. "Manual Triage" .-> Res["Issue Log Resolution"]
    Res -. "Evolve Rules / Wiki / New Specs" .-> W
```

### How the Lifecycle Works
1. **Research & External Reconciliation — Optional ([`research-lifecycle`](.agents/skills/research-lifecycle/SKILL.md))**: Used when exploring major architectural choices or cross-cutting designs; smaller features, refactors, and bugfixes can skip research and start directly at **Spec Author**. Researches start in `specs/researches/` as `Draft` (with zero production code edits), and externally authored drafts are audited and reconciled against the living codebase (`gradle/libs.versions.toml`, `iosApp/project.yml`, `AGENTS.md`, `wiki/`) before approval (`Accepted`) and decomposition (`Decomposed`) into parallelizable waves of child specs.
2. **Spec Authoring & Collision-Safe IDs — Default Entry Point ([`spec-author`](.agents/skills/spec-author/SKILL.md))**: Any implementation can begin directly here (or from a decomposed research). Features, refactors, and bugfixes are sized as **Standard** or **Lite Bugfix** specs under `specs/NN_<slug>.md` using collision-safe numbering across `specs/`, `specs/archive/`, `main:specs/steps.md`, and local branches, plus a pre-merge ID check for parallel worktrees. Execution never starts without explicit human approval.
3. **Scoped Worktree Execution & Review Gates ([`spec-execute`](.agents/skills/spec-execute/SKILL.md))**: Agents pick the next `Approved` spec whose dependencies are archived, isolate work in a dedicated git worktree (`spec_<NN>_<slug>`), run a pre-flight drift check against `main` and any parent research, capture ephemeral *Before/After* UI snapshots ([`ui-visual-review`](.agents/skills/ui-visual-review/SKILL.md)), pass platform builds and linters ([`verification-and-linting`](.agents/skills/verification-and-linting/SKILL.md)), and pause at a human approval gate.
4. **Completion, Immutable Archival & Knowledge Sync ([`spec-complete`](.agents/skills/spec-complete/SKILL.md))**: Approved specs record exact verification outputs, update affected [`wiki/`](wiki/README.md) pages (keeping skills lean and free of bloat), re-verify ID uniqueness against `main`, move to immutable [`specs/archive/`](specs/archive), register in [`specs/steps.md`](specs/steps.md), auto-archive completed parent researches into [`specs/researches/archive/`](specs/researches/archive), and clean up the worktree.
5. **Two-Stage Knowledge Evolution Loop**: Systemic friction, doc drift, or tooling gaps discovered during sessions are logged in [`wiki/issue-log.md`](wiki/issue-log.md) via [`session-issue-capture`](.agents/skills/session-issue-capture/SKILL.md) and triaged manually on demand via [`issue-log-resolution`](.agents/skills/issue-log-resolution/SKILL.md).

### Key Agentic Files & Directories
* **Root Invariants**: [`AGENTS.md`](AGENTS.md) (lean repo-wide rules & skill index) and [`GEMINI.md`](GEMINI.md) (entrypoint pointer).
* **Living System Wiki**: [`wiki/README.md`](wiki/README.md) — single source of current truth ([`architecture-and-modules.md`](wiki/architecture-and-modules.md), [`business-rules.md`](wiki/business-rules.md), [`design-systems-and-navigation.md`](wiki/design-systems-and-navigation.md), [`performance-and-memory.md`](wiki/performance-and-memory.md), [`adr-index.md`](wiki/adr-index.md), and [`issue-log.md`](wiki/issue-log.md)).
* **Specs & Research Registry**: [`specs/README.md`](specs/README.md) (canonical status enums, sizing, and folder rules), [`specs/steps.md`](specs/steps.md) (compact index of all archived specs and researches), [`specs/archive/`](specs/archive), and [`specs/researches/archive/`](specs/researches/archive).
* **Modular Agent Skills ([`.agents/skills/`](.agents/skills))**:
  * *Lifecycle*: [`research-lifecycle`](.agents/skills/research-lifecycle/SKILL.md), [`spec-author`](.agents/skills/spec-author/SKILL.md), [`spec-execute`](.agents/skills/spec-execute/SKILL.md), [`spec-complete`](.agents/skills/spec-complete/SKILL.md).
  * *Knowledge Evolution*: [`session-issue-capture`](.agents/skills/session-issue-capture/SKILL.md), [`issue-log-resolution`](.agents/skills/issue-log-resolution/SKILL.md).
  * *Verification & Domain Runbooks*: [`verification-and-linting`](.agents/skills/verification-and-linting/SKILL.md), [`ui-visual-review`](.agents/skills/ui-visual-review/SKILL.md), [`kmp-architecture`](.agents/skills/kmp-architecture/SKILL.md), [`kmp-testing`](.agents/skills/kmp-testing/SKILL.md), [`android-m3-design`](.agents/skills/android-m3-design/SKILL.md), [`ios-glass-design`](.agents/skills/ios-glass-design/SKILL.md), [`localization`](.agents/skills/localization/SKILL.md).

### Engineering Quality Policies
* **Zero Warning Policy**: Code changes must produce zero compiler warnings and clean lint reports.
* **Platform Build Policy**: Any change affecting `shared/`, `:core:*`, `:feature:*`, or platform logic must verify both Android and iOS targets; Apple-specific changes (`iosApp/**`, Apple Kotlin source sets, framework config) must also build `macosApp`.

---

## 🚀 How to Build and Run

### 📋 Prerequisites
* **macOS** (Required to compile the iOS and macOS native targets)
* **Android Studio Ladybug / Koala+** with the **Kotlin Multiplatform Mobile** plugin
* **Xcode 15+ / 16+**
* **JDK 17** or newer
* **XcodeGen** (`brew install xcodegen`)

### 🤖 Running the Android Application
1. Open the project folder in **Android Studio**.
2. Allow Gradle to sync dependencies.
3. Select `androidApp` in the run configuration dropdown.
4. Launch on an Android Emulator (API 29+) or connected physical device.

Command-line build:
```bash
./gradlew :androidApp:assembleDebug
```

### 🍎 Running the iOS Application
The shared KMP framework compiles for iOS device and simulator architectures (`iosArm64`, `iosSimulatorArm64`).

1. Generate the Xcode project:
   ```bash
   xcodegen generate --spec iosApp/project.yml
   ```
2. Open `iosApp/iosApp.xcodeproj` in **Xcode**.
3. Select the `iosApp` scheme and an iOS Simulator (iPhone 15+ / iOS 17+).
4. Build and run with **⌘R**.

Command-line verification (XcodeGen + iOS Simulator build):
```bash
xcodegen generate --spec iosApp/project.yml && xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO
```

To compile only the shared KMP framework for Apple Silicon simulator:
```bash
./gradlew :shared:compileKotlinIosSimulatorArm64
```

### 💻 Running the macOS Application
The macOS desktop app shares the same codebase and Xcode project:
1. Open `iosApp/iosApp.xcodeproj` in **Xcode**.
2. Select the `macosApp` scheme in the top toolbar.
3. Build and run with **⌘R**.

### 🧪 Testing & Verification
Execute the shared multiplatform integration and package-level test suite:
```bash
./gradlew :shared:allTests
```

### 🧹 Code Quality & Static Analysis
Run project linters before submitting changes:
```bash
# Kotlin linting & static analysis
./gradlew ktlintCheck detekt

# Automatically format Kotlin code
./gradlew ktlintFormat

# Swift linting & formatting checks
swiftformat --lint .
swiftlint lint iosApp/iosApp

# Automatically format Swift code
swiftformat .
```

---

## 📜 Unsplash API Compliance Guidelines

When modifying views or business logic, always follow the Unsplash API developer requirements:
* **Direct Hotlinking**: Never cache or host Unsplash image files on intermediate third-party servers. Display photos utilizing direct URLs returned by the Unsplash API.
* **Parameter Preservation**: Preserve all `ixid` tracking parameters in image request query strings.
* **Photographer Attribution**: Display photographer names and profile pictures prominently, including clickable links back to their Unsplash profile with UTM referral tracking parameters (`utm_source=ImageFeedApp&utm_medium=referral`).
* **Download Tracking**: Ensure that photo download and save actions trigger the designated `photo.links.download_location` endpoint.
* **Retina CDN Optimization**: Multiply layout points by display scale (`UIScreen.main.scale` on iOS/macOS, display density on Android) when constructing `&w=` URL parameters to deliver sharp Retina imagery without requesting excessive raw file dimensions.
