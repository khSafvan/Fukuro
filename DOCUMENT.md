# Fukurō — Engineering & Contributor Guide

Welcome to the **Fukurō** (フクロウ) engineering and contributor guide. This document is the comprehensive, deep-technical reference for setting up the development environment, understanding the application architecture and dependency graph, adhering to Compose and Live Edit conventions, running Linux and emulator testing workflows, and contributing code to the project.

---

## 1. Core Engineering Principles

Every architectural and implementation decision in Fukurō adheres to four foundational engineering rules:

1. **Native First (100% Kotlin & Jetpack Compose)**: No cross-platform abstraction bridges (e.g. React Native, Flutter). Continuous high-resolution bitmap decoding, memory-mapped I/O, and GPU texture uploading require direct JVM and native C++ control.
2. **Own Your Data**: Sync engines target user-controlled infrastructure (primarily private Git repositories via JGit). No centralized tracking, no proprietary databases, no mandatory accounts.
3. **Cut, Don't Carry**: We do not maintain legacy workarounds, dead code paths, or site-specific subsystems (such as E-Hentai/ExHentai tables). Code that does not directly serve high-performance manga and manhwa reading is removed.
4. **Modern OS Baseline (Android 12+ / API 31+)**: We reject pre-Android 12 compatibility shims. We leverage modern Android capabilities directly: Material You dynamic theming, Vulkan baseline, Splash Screen API, and high-performance background concurrency.

---

## 2. Architecture & Dependency Overview

### Module Structure

The project is organized into cohesive Gradle modules to enforce separation of concerns, improve compilation isolation, and maximize Gradle build caching:

```
Fukuro/
├── app/                  # Application entry point, navigation, DI wiring, background workers
├── baseline-profile/     # AOT Macrobenchmark compilation profiles for instant cold starts
├── core/
│   └── common/          # Low-level primitives, coroutine dispatchers, reactive extensions
├── core-metadata/        # Tracker schemas, rating metadata, and tag definitions
├── data/                 # SQLite database, DAOs, repositories, OkHttp network engine
├── domain/               # Pure Kotlin domain entities, business logic, interactor use cases
├── i18n/                 # Core multilingual translation strings
├── i18n-sy/              # Extended community translation sets
├── presentation-core/    # Design system, Compose theme tokens, icons, and base styling
├── presentation-widget/  # Home screen widgets and interactive Glance micro-components
├── scripts/              # Automated developer CLI utilities (run, check, build, clean)
├── source-api/           # Source interfaces, HTTP abstractions, and catalogue models
└── source-local/         # Local folder scanner and offline comic archive parser
```

#### Module Responsibilities

| Module | Purpose & Scope | Direct Dependencies |
|---|---|---|
| **`:domain`** | Core business models (`Manga`, `Chapter`, `Category`, `Track`) and use cases. Pure Kotlin with zero Android framework dependencies. | Pure Kotlin |
| **`:data`** | Implements domain repository interfaces. Handles SQLite database operations, migrations, preferences, and network dispatchers. | `:domain`, `:core:common` |
| **`:presentation-core`** | Houses the Jetpack Compose design system, color palettes, typography, and reusable UI elements. | `:core:common` |
| **`:presentation-widget`** | Glance-based Android home screen widgets and glanceable reading list components. | `:domain`, `:core:common` |
| **`:app`** | Ties modules together. Contains screen composables, `MainActivity`, `ReaderActivity`, Injekt/Koin DI graph, and application lifecycle. | All modules |
| **`:source-api`** | Public interfaces implemented by external manga and comic source extensions. | `:core:common` |
| **`:source-local`** | Scans local filesystem archives (`.cbz`, `.cbr`, `.zip`, `.epub`) and manages local chapter metadata. | `:source-api`, `:domain`, `:core:common` |
| **`:baseline-profile`** | Generates Android Baseline Profiles using AndroidX Benchmark to optimize AOT DEX compilation. | `:app` |

---

### Dependency Injection (DI) Graph

Fukurō uses **Injekt** (`uy.kohesive.injekt`) as its primary lightweight service locator and dependency injection container across the core architecture, supplemented by **Koin** (`io.insert-koin`) in specific SY modules.

- **Initialization**: Singletons and factories are registered during application startup inside `App.onCreate()`:
  - `AppModule`: Registers database instances, network helpers, caches (`ChapterCache`, `CoverCache`), download managers, and image savers.
  - `PreferenceModule`: Injects typed preferences (`SourcePreferences`, `ReaderPreferences`, `SecurityPreferences`, `UiPreferences`).
  - `DomainModule` & `SYDomainModule`: Injects interactor use cases (`GetManga`, `GetChaptersByMangaId`, `UpdateManga`).
- **Resolution**:
  - In non-UI classes, inject via `Injekt.get<T>()` or property delegate `by injectLazy()`.
  - In ViewModels / ScreenModels, inject dependencies through constructor parameters or resolve once upon initialization.
  - **Do not** pass Injekt singletons as default parameters into Composable functions, as this disrupts Compose compiler stability tracking.

---

### Core Migration Dependencies & Responsibilities

Four core low-level libraries power the modernized subsystems:

1. **Cronet**
   - **Role**: Chromium network stack integration.
   - **Responsibility**: Provides high-throughput HTTP/2 and HTTP/3 connection multiplexing, native QUIC protocol transport, robust DNS caching, and reduced handshake latency for downloading chapter pages across congested networks.
2. **JGit**
   - **Role**: Pure-Java Git implementation (`org.eclipse.jgit`).
   - **Responsibility**: Drives the event-sourced Git-backed synchronization engine. Connects directly to remote private Git repositories (GitHub, GitLab, self-hosted Gitea) over HTTPS using Personal Access Tokens (PATs) without requiring native command-line Git binaries on the device.
3. **Native Bundled SQLite (libsqliteJni)**
   - **Role**: High-performance upstream SQLite C-library (`androidx.sqlite:sqlite-bundled`).
   - **Responsibility**: Replaces Android's stock framework SQLite bindings with modern SQLite C-libraries configured with Write-Ahead Logging (`PRAGMA journal_mode = WAL`), memory-mapped I/O (`PRAGMA mmap_size = 268435456`), and bundled query optimizations, guaranteeing sub-16ms query times for collections with thousands of chapters while guaranteeing full 16KB page size compatibility on modern Android.
4. **NCNN**
   - **Role**: Tencent mobile neural network computing engine.
   - **Responsibility**: High-efficiency Vulkan GPU accelerated inference on mobile chipsets, enabling on-device super-resolution / upscaling models (Waifu2x / Real-CUGAN) for manga panels without cloud dependencies.

---

## 3. Development Environment & Build Setup

### Prerequisites

| Tool | Required Version | Notes |
|---|---|---|
| **Android Studio** | Ladybug (2024.2.1+) or newer | Essential for Compose Live Edit support. |
| **JDK** | Java 17 or Java 21 | OpenJDK 17/21 or Eclipse Temurin. |
| **Android SDK** | `compileSdk = 37`, `targetSdk = 36`, `minSdk = 31` | Android 12.0+ (API 31+) hard baseline. |
| **Gradle** | 8.13+ (via `./gradlew` wrapper) | Configured in `gradle/wrapper/gradle-wrapper.properties`. |
| **Virtualization** | `/dev/kvm` read/write access | Required for hardware-accelerated AVD emulation on Linux. |

### Environment Configuration

1. **`local.properties`**: Android Studio creates this file automatically, or you can create it manually at the repository root:
   ```properties
   sdk.dir=/home/username/Android/Sdk
   ```
2. **API Secrets (Optional)**:
   - **Google Drive Sync**: Place client credentials at `app/src/main/assets/client_secrets.json`. If omitted, local debug builds compile cleanly, and only Google Drive synchronization is disabled.
   - **Firebase**: Firebase configuration is optional. If `google-services.json` is not present, `FirebaseConfig` gracefully no-ops.
3. **Signing Configurations**:
   - **Debug builds**: Automatically signed with Android's built-in debug keystore (`~/.android/debug.keystore`).
   - **Release builds**: Configured in CI via environment secrets (`SIGNING_KEY`, `ALIAS`, `KEY_STORE_PASSWORD`, `KEY_PASSWORD`).

---

## 4. Single Unified Build Variant & Release Pipeline

Following flavor consolidation, the repository operates on a single unified build variant setup:

- **Build Types**:
  - `debug`: Development build with `.debug` package suffix (`eu.kanade.tachiyomi.fukuro.debug`), pseudo-locales enabled, and debugging tools attached.
  - `release`: Minified, obfuscated, and optimized build with R8/ProGuard enabled (`isMinifyEnabled = true`, `isShrinkResources = true`).
  - `benchmark`: Specialized build type inheriting from release for Baseline Profile generation.
- **ABI Splits**:
  Configured in `app/build.gradle.kts`:
  - `arm64-v8a`: Modern 64-bit ARM devices.
  - `armeabi-v7a`: Legacy 32-bit ARM devices.
  - `x86_64`: 64-bit emulators and Intel/AMD Chromebooks.
  - `x86`: 32-bit x86 environments.
  - `universal`: Combined APK containing all native ABIs.
- **Baseline Profiles**:
  The `:baseline-profile` module uses AndroidX Macrobenchmark to trace critical user journeys (cold startup, library scrolling, reader opening) and writes compiled DEX rules directly into `app/src/main/baselineProfiles/`.

### CI/CD Workflow

GitHub Actions automates continuous integration and releases:
- `.github/workflows/build_check.yml`: Triggered on pull requests. Runs Spotless checks, compiles the debug APK, and uploads the resulting build artifact.
- `.github/workflows/build_push.yml`: Triggered on pushes to the `release` branch. Assembles the release variant, executes unit tests, signs ABI-split APKs with production keys, and publishes release packages (`Fukuro.apk`, `Fukuro-arm64-v8a.apk`, etc.) to GitHub Releases.

---

## 5. Automated Developer CLI Suite

All developer automation scripts are located in [`scripts/`](scripts/) and feature error detection, colored terminal output, and non-zero exit codes on failure:

```bash
# ==============================================================================
# 1. Master Pipeline: Check -> Test -> Build -> Launch Emulator -> Install -> Run
# ==============================================================================
./scripts/run.sh

# Fast iterative UI testing (skips unit tests):
./scripts/run.sh --skip-test

# Target a specific Android Virtual Device:
./scripts/run.sh --avd Pixel_10a

# Clean build before assembling and running:
./scripts/run.sh --clean

# Stream app logcat output after launch:
./scripts/run.sh --logcat

# ==============================================================================
# 2. Code Quality & Spotless Formatting
# ==============================================================================
./scripts/check.sh             # Validates shell syntax and checks Kotlin formatting
./scripts/check.sh --apply     # Automatically fixes all formatting issues with spotlessApply
./scripts/check.sh --test      # Runs Spotless checks and unit tests together

# ==============================================================================
# 3. APK Assembling
# ==============================================================================
./scripts/build.sh debug       # Compiles debug APK and lists ABI outputs with file sizes
./scripts/build.sh release     # Compiles release build variant
./scripts/build.sh --clean     # Cleans before compiling

# ==============================================================================
# 4. Safe Cleaning
# ==============================================================================
./scripts/clean.sh             # Safely removes module build/ directories
./scripts/clean.sh --all       # Deep cleans build/, .cxx, native cache, and .gradle
```

### Manual Gradle Commands

```bash
# Build Debug APKs (produces universal + ABI split APKs)
./gradlew assembleDebug

# Build Release APKs
./gradlew assembleRelease

# Run Unit Tests
./gradlew test

# Verify & Apply Code Formatting
./gradlew spotlessCheck
./gradlew spotlessApply
```

---

## 6. Testing & Running Workflows

### A. Android Studio & Emulator

1. Open the project in Android Studio (Ladybug or newer).
2. Allow Gradle sync to finish.
3. Select the `debug` build variant in the **Build Variants** panel.
4. Select your target AVD (API 31+) or connected device.
5. Click **Run** (`Shift+F10`) or **Debug** (`Shift+F9`).

---

### B. Linux Testing via Waydroid

Fukurō is actively developed and tested on Linux using [Waydroid](https://waydro.id/), an LXC container-based Android runtime that runs Android without emulation overhead.

#### 1. Start Waydroid & Sideload APK
Ensure the Waydroid session is active, then install the built debug APK:
```bash
# Start Waydroid container session
waydroid session start

# Install universal debug APK
waydroid app install app/build/outputs/apk/debug/app-universal-debug.apk
```

#### 2. Launch Fukurō
Launch the application directly using its debug package name:
```bash
waydroid app launch eu.kanade.tachiyomi.fukuro.debug
```

#### 3. Waydroid Considerations
- **GApps vs. Vanilla Images**: The unified build runs cleanly on both vanilla and GApps Waydroid images; Firebase and Google Play Services calls gracefully no-op when absent.
- **Container Networking & DNS**: If manga source chapters time out or fail to load inside the Waydroid container, enable **DNS-over-HTTPS** in Fukurō (`More → Settings → Advanced → DNS-over-HTTPS → Cloudflare / Google`) to bypass container bridge DNS issues.
- **Shared Storage / Backups**: You can transfer `.tachibk` backups or local chapter archives directly into Waydroid through the host's shared media directory:
  ```bash
  cp -r ~/Downloads/MyManga ~/.local/share/waydroid/data/media/0/Download/
  ```
- **ADB Integration**: When Waydroid is active, it automatically binds to `localhost:5555` or registers in `adb devices`, allowing standard ADB commands and Live Edit pushes to work seamlessly.

---

### C. Physical Android Phone via USB Debugging

If your development host lacks hardware virtualization for an AVD emulator:

1. **Enable Developer Options**: On your Android 12+ device, open **Settings → About Phone** and tap **Build Number** 7 times.
2. **Enable USB Debugging**: In **Settings → System → Developer Options**, toggle on **USB Debugging**.
3. **Connect Device**: Connect your phone to your host machine via USB. Tap **Allow** on the USB debugging authorization prompt.
4. **Verify ADB Connection**:
   ```bash
   adb devices
   # Output should list your device as 'device'
   ```
5. **Install & Stream Logs**:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-universal-debug.apk
   adb shell am start -n eu.kanade.tachiyomi.fukuro.debug/eu.kanade.tachiyomi.ui.main.MainActivity
   adb logcat -s "Fukuro" "logcat"
   ```

---

## 7. Android Studio Live Edit & Jetpack Compose Conventions

Fukurō is optimized for **Android Studio Live Edit** (hot-reloading composables directly on running emulators, physical phones, or Waydroid). To ensure Live Edit can re-inject composable functions without resetting state or restarting activities, follow these four architectural conventions:

### A. State Hoisting (Unidirectional Data Flow)
- **Never** declare `remember { mutableStateOf(...) }` inside list cells, grid items, or nested sub-components.
- **Hoist state** to the screen's `ScreenModel` / `ViewModel` (exposed as an immutable `StateFlow`) or to the top-level screen container.
- Pass state down as immutable arguments and user actions up as event lambdas (`onItemClick`, `onFavoriteToggle`).

### B. Predictable Parameters & Stability Inference
- Annotate domain and UI data classes passed to composables with `@Immutable` (e.g. `Manga`, `Chapter`, `Category`, `LibraryItem`).
- **Never** inject service singletons (such as `Injekt.get<SourceManager>()`) as default constructor parameters of UI data classes. Resolve services at call sites or in ScreenModels to prevent breaking compiler stability inference.
- Annotate UI interfaces with `@Stable` so the Compose runtime can safely skip unnecessary recompositions.

### C. Zero Top-Level Side Effects
- **Never** execute disk reads, database queries, or network calls directly inside a composable function body (e.g. `Injekt.get<Preferences>().get()` or `.await()`).
- Cache one-time preference references with `remember { Injekt.get<Preferences>() }`.
- Collect dynamic flows using `.collectAsState()` or within `LaunchedEffect(key)`.

### D. Modular UI Chunks
- Avoid giant monolithic composable functions (e.g. 200+ lines defining an entire screen).
- Deconstruct screens into single-responsibility sub-containers (e.g. `TopBarContainer`, `BottomBarContainer`, `GridContent`).
- When a styling attribute is modified in a small sub-composable, Live Edit re-renders only that specific node without recompiling the surrounding screen hierarchy.

### Interactive `@PreviewLightDark` Micro-Components
Develop style-heavy micro-components in isolation using `@PreviewLightDark`:
- **Library Grid Items**: `MangaCompactGridItem` and `MangaComfortableGridItem` in [CommonMangaItem.kt](file:///home/zack/Workshop/Fukuro/app/src/main/java/eu/kanade/presentation/library/components/CommonMangaItem.kt).
- **Reader Overlays**: `ReaderTopBar` and `ReaderBottomBar` in [ReaderTopBar.kt](file:///home/zack/Workshop/Fukuro/app/src/main/java/eu/kanade/presentation/reader/appbars/ReaderTopBar.kt) and [ReaderBottomBar.kt](file:///home/zack/Workshop/Fukuro/app/src/main/java/eu/kanade/presentation/reader/appbars/ReaderBottomBar.kt).
- Always wrap preview instances in `TachiyomiPreviewTheme` to verify light and dark Material You palettes concurrently.

---

## 8. Known Issues & Troubleshooting

| Symptom | Cause | Solution |
|---|---|---|
| **Emulator crashes or hangs on launch** | Corrupted AVD snapshot loading. | Start emulator with `./scripts/run.sh` (which includes `-no-snapshot-load`) or start emulator manually with `emulator -avd <name> -no-snapshot-load`. |
| **Manga images fail to load in Waydroid** | Container bridge network DNS failure. | Open Fukurō settings: **More → Settings → Advanced → DNS-over-HTTPS** and select **Cloudflare** or **Google**. |
| **Spotless check fails during build** | Kotlin or XML formatting does not match KtLint rules. | Run `./scripts/check.sh --apply` or `./gradlew spotlessApply` to automatically format all files. |
| **Out of memory during Gradle build** | Insufficient memory allocated to Gradle daemon. | Verify `org.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m` in `gradle.properties`. |
| **Live Edit drops state on code change** | State declared in leaf composables instead of hoisted. | Hoist state to the parent screen container or ViewModel/ScreenModel using `StateFlow`. |
| **`/dev/kvm` permission denied** | Host user is not in the `kvm` user group. | Run `sudo usermod -aG kvm $USER` and log out/log back in. |

---

## 9. Contribution Standards & Pull Request Workflow

### Code Style & Spotless Formatting
All Kotlin, Gradle Kotlin DSL, and XML files must pass Spotless checks before being merged:
```bash
# Verify formatting
./scripts/check.sh

# Automatically apply formatting fixes
./scripts/check.sh --apply
```

### Commit Message Conventions
Commit messages must adhere to the [Conventional Commits](https://www.conventionalcommits.org/) specification:
- `feat(rendering): implement compose webtoon texture slicing`
- `perf(storage): replace UniFile traversal with java.io.File NIO channels`
- `refactor(sync): introduce append-only journal event schema`
- `fix(network): resolve cf_clearance cookie injection race condition`
- `docs(readme): synchronize PRD roadmap and developer scripts`

### Pull Request Verification Checklist
Before submitting a PR:
- [ ] `./scripts/check.sh` passes with zero formatting errors.
- [ ] `./gradlew test` passes all unit test suites.
- [ ] `./scripts/build.sh debug` compiles successfully.
- [ ] New UI components include interactive `@PreviewLightDark` functions where applicable.
- [ ] Commit history is clean and follows conventional commit semantics.

---

## 10. PRD Implementation Blueprint (The Micro-Phased Roadmap)

To maximize development velocity, maintain architectural integrity, and enable a strict **divide-and-conquer** execution model, all roadmap initiatives are decomposed into granular, single-focus micro-phases. Each phase addresses a tightly bounded subsystem with explicit files in scope and automated verification criteria.

```
┌───────────────────────────────────────────────────────────────────────────────────┐
│                               FUKURŌ ROADMAP PHASES                               │
├───────────────────────┬───────────────────────────┬───────────────────────────────┤
│ Track 1: Baseline     │ Track 2: Storage & DB     │ Track 3: Compose Reader Core  │
│  ├ 1.1 minSdk 31 Bump │  ├ 2.1 SQLite PRAGMAs     │  ├ 3.1 Hardware Canvas Base   │
│  ├ 1.2 Great SY Purge │  ├ 2.2 Bundled Driver │  ├ 3.2 Texture Slicing        │
│  └ 1.3 M3/Compose Mod │  ├ 2.3 NIO File Traversal │  ├ 3.3 Bitmap Memory Pool     │
│                       │  └ 2.4 Archive Parsers    │  ├ 3.4 Velocity Prefetcher    │
│                       │                           │  ├ 3.5 AVIF/JXL Decoders      │
│                       │                           │  └ 3.6 Legacy Viewer Removal  │
├───────────────────────┼───────────────────────────┼───────────────────────────────┤
│ Track 4: Futon Reader │ Track 5: In-App Extension │ Track 6: Event-Sourced Sync   │
│  ├ 4.1 Thumbnail Strip│  ├ 5.1 Sandbox Storage    │  ├ 6.1 Journal Domain Model   │
│  ├ 4.2 Edge Blending  │  ├ 5.2 DexClassLoader     │  ├ 6.2 Mutation Recorder      │
│  └ 4.3 Margin Trim    │  ├ 5.3 Silent Updater     │  ├ 6.3 JGit Remote Adapter    │
│                       │  └ 5.4 Futon Parsers      │  ├ 6.4 Replay & Conflict Res  │
│                       │                           │  └ 6.5 Cloud Backup Adapters  │
├───────────────────────┼───────────────────────────┼───────────────────────────────┤
│ Track 7: Anti-Censor  │ Track 8: Discover & Polish│ Track 9: On-Device AI Stretch │
│  ├ 7.1 TLS Fragment   │  ├ 8.1 Discovery Hub      │  ├ 9.1 NCNN & Vulkan Setup    │
│  ├ 7.2 Cloudflare Solv│  ├ 8.2 Dynamic Material   │  └ 9.2 Waifu2x/CUGAN Inference│
│  └ 7.3 Cronet Network │  ├ 8.3 Baseline Profiles  │                               │
│                       │  └ 8.4 CI/CD Pipeline     │                               │
└───────────────────────┴───────────────────────────┴───────────────────────────────┘
```

---

### Track 1 — Baseline & Clean Slate

#### Phase 1.1: Android 12+ (API 31+) Hard Baseline [COMPLETED]
- **Goal**: Establish the hard minimum platform baseline and eliminate obsolete Android 8–11 compatibility branches.
- **Tasks**:
  1. Set `android-sdk-min = "31"` in `gradle/mihon.versions.toml`.
  2. Remove obsolete `Build.VERSION.SDK_INT < Build.VERSION_CODES.S` runtime checks across all modules.
  3. Remove pre-Android 12 permission request flows (e.g., legacy external storage runtime prompts).
  4. Remove legacy `OsTooOldCheck` and old exact-alarm shims.
- **Affected Modules**: Root `build-logic`, `gradle/mihon.versions.toml`, `app`, `core:common`.
- **Verification**: `./scripts/check.sh` passes; `./scripts/build.sh debug` compiles with zero minSdk warnings.

#### Phase 1.2: The Great SY Purge (Dead Subsystem Extraction) [COMPLETED]
- **Goal**: Strip dead weight inherited from TachiyomiSY before touching database or storage layers.
- **Tasks**:
  1. Delete `EHentai.kt`, `Exhentai.kt`, `EHentaiUpdateWorker.kt`, `EHentaiUpdateHelper.kt`, and `EHentaiUpdaterStats.kt`.
  2. Remove E-Hentai search metadata schemas (`EHentaiSearchMetadata.kt`), UI adapters, and related database migration routines.
  3. Purge associated mipmaps (`ic_ehentai_source.png`) and obsolete translation string entries.
- **Affected Modules**: `app`, `source-api`, `data`, `i18n-sy`.
- **Verification**: `./gradlew test` passes; search for `EHentai` yields zero functional references.

#### Phase 1.3: Compose & Material 3 Optimization [COMPLETED]
- **Goal**: Complete conversion to pure Material 3 / Material You baseline and verify Compose compiler optimizations.
- **Tasks**:
  1. Purge residual `Theme.AppCompat` XML style declarations and deprecated support wrappers.
  2. Verify Compose Compiler Strong Skipping mode is active across all feature modules.
  3. Ensure all domain UI models (`Manga`, `Chapter`, `Category`) are marked `@Immutable` / `@Stable`.
- **Affected Modules**: `presentation-core`, `app`, `gradle/build-logic`.
- **Verification**: `./gradlew assembleDebug` with Compose metrics logging reports 100% stable parameter signatures for library and reader composables. StrongSkipping active across all Compose targets.

---

### Track 2 — Storage & Database Overhaul

#### Phase 2.1: SQLite Concurrency PRAGMAs & WAL Mode [COMPLETED]
- **Goal**: Tune database connection parameters for maximum concurrent throughput.
- **Tasks**:
  1. Configure SQLDelight driver initialization with Write-Ahead Logging (`PRAGMA journal_mode = WAL`).
  2. Set `PRAGMA synchronous = NORMAL`, `PRAGMA temp_store = MEMORY`, and `PRAGMA mmap_size = 268435456` (256MB).
  3. Enable multi-connection read pool for background queries (`MultipleReadersSingleWriter(isWal = true)`).
- **Affected Modules**: `data`, `app`.
- **Verification**: Chapter query execution time for a 5,000-item library drops under 16ms in benchmark runs.

#### Phase 2.2: Native Bundled SQLite Driver Migration [COMPLETED]
- **Goal**: Replace Android framework SQLite bindings with high-performance native SQLite C-libraries via `androidx.sqlite:sqlite-bundled` (`BundledSQLiteDriver`).
- **Tasks**:
  1. Leverage `androidx.sqlite:sqlite-bundled` native driver in `gradle/libs.versions.toml`.
  2. Bind `BundledSQLiteDriver` with `AndroidxSqliteDriver` in `AppModule.kt` utilizing `MultipleReadersSingleWriter` concurrency.
  3. Configure ProGuard/R8 keep rules for native JNI entry points.
- **Affected Modules**: `data`, `app`.
- **Verification**: Database migrations run cleanly; UI cold-starts without database locking exceptions.

#### Phase 2.3: `MANAGE_EXTERNAL_STORAGE` & Direct NIO File Traversal [COMPLETED]
- **Goal**: Replace slow Android `UniFile` and DocumentTree wrappers with direct filesystem channels.
- **Tasks**:
  1. Declare `MANAGE_EXTERNAL_STORAGE` in `AndroidManifest.xml`.
  2. Refactor `ChapterCache` and `DiskUtil` to use standard `java.io.File` and `java.nio.file.Path` / `FileChannel` / `Files.walk` / `Files.newDirectoryStream`.
  3. Replace `UniFile` copy calls in chapter download workers with streaming NIO byte buffers and `FileChannel.transferFrom`.
- **Affected Modules**: `core:common`, `data`, `app`.
- **Verification**: Benchmark chapter indexing and file discovery speed; achieve a 5x speedup over DocumentFile.

#### Phase 2.4: Local Comic Archive Parser Modernization [COMPLETED]
- **Goal**: Accelerate offline comic reading (`.cbz`, `.cbr`, `.zip`, `.epub`).
- **Tasks**:
  1. Refactor `:source-local` archive readers to utilize memory-mapped file channels for zip and tar entry lookups (`Os.mmap` in `ArchiveReader`).
  2. Stream image entries directly to the decode buffer without staging temporary intermediate files on disk (`ArchiveReaderMode.LOAD_FROM_FILE`).
- **Affected Modules**: `source-local`, `domain`, `core:common`.
- **Verification**: Instantaneous (<100ms) chapter opening for a 500MB `.cbz` archive.

---

### Track 3 — High-Performance Compose Rendering Engine

#### Phase 3.1: Hardware Compose Canvas Reader Foundation
- **Goal**: Build the Compose-native reader canvas to replace legacy Android View subsystems.
- **Tasks**:
  1. Implement a hardware-accelerated Compose `Canvas` reader viewer supporting bidirectional scroll and page snapping.
  2. Implement fluid pan, double-tap zoom, and pinch-to-zoom gestures using Compose pointer input modifiers.
- **Affected Modules**: `app` (reader presentation package).
- **Verification**: Smooth 60fps pan and zoom on high-resolution test manga pages.

#### Phase 3.2: Manhwa/Webtoon Texture Slicing
- **Goal**: Eliminate GPU texture memory allocation crashes on long vertical manhwa strips.
- **Tasks**:
  1. Implement bitmap slicing logic: images exceeding 4,000px in vertical dimension are partitioned into sub-bitmaps at decode time.
  2. Render sliced tiles contiguously with zero sub-pixel seam artifacts.
- **Affected Modules**: `app`, `core:common`.
- **Verification**: Zero `GL_OUT_OF_MEMORY` crashes and zero dropped frames when rendering a 20,000px continuous webtoon chapter.

#### Phase 3.3: Bitmap Memory Recycling Pool
- **Goal**: Eliminate GC pause spikes during rapid vertical scrolling.
- **Tasks**:
  1. Implement a reusable bitmap buffer pool utilizing `BitmapFactory.Options.inBitmap`.
  2. Recycle off-screen tile memory back into the allocation pool as pages leave the view buffer.
- **Affected Modules**: `core:common`, `app`.
- **Verification**: Memory allocations remain flat during rapid 100-page scrolling in Android Studio Memory Profiler.

#### Phase 3.4: Velocity-Based Ahead-of-Scroll Prefetcher
- **Goal**: Ensure next pages are fully decoded in memory before the user scrolls them into view.
- **Tasks**:
  1. Track reader scroll velocity vectors and direction.
  2. Dynamically prefetch and decode 3 to 5 pages ahead of current viewport position in non-blocking I/O coroutines.
- **Affected Modules**: `app` (reader interactor).
- **Verification**: Zero white placeholders or loading spinners visible during normal or fast continuous reading.

#### Phase 3.5: Native Image Decoders (AVIF & JPEG XL)
- **Goal**: Add high-efficiency next-gen image format decoders.
- **Tasks**:
  1. Integrate native C++ decoding libraries (`libavif`, `libjxl`) via CMake/NDK.
  2. Expose streaming JNI decoders directly into the reader's bitmap allocation pool.
- **Affected Modules**: `core:common`, `app`.
- **Verification**: Successful decode and render of AVIF and JXL test chapters with lower RAM utilization.

#### Phase 3.6: Deprecation & Removal of Legacy Reader Views
- **Goal**: Eliminate all obsolete view hierarchies.
- **Tasks**:
  1. Delete `SubsamplingScaleImageView` and legacy custom Android View layouts.
  2. Remove XML reader layouts and transition reader navigation fully to Compose navigation.
- **Affected Modules**: `app`.
- **Verification**: Project contains zero references to `SubsamplingScaleImageView` and `./scripts/check.sh` passes.

---

### Track 4 — Futon-Inspired Reader UX Polish

#### Phase 4.1: Visual Page Thumbnail Scrubber Strip
- **Goal**: Provide intuitive, visual chapter navigation (inspired by Kotatsu / Futon).
- **Tasks**:
  1. Generate and cache low-resolution micro-thumbnails during chapter prefetch.
  2. Implement an interactive horizontal bottom scrubber that displays live thumbnail cards as the user scrubs.
- **Affected Modules**: `app` (reader UI).
- **Verification**: Scrubbing across chapters shows instant visual previews without hitching reader scrolling.

#### Phase 4.2: Dynamic Edge Color Blending for Webtoons
- **Goal**: Eliminate jarring black/white contrast borders on irregular webtoon strips.
- **Tasks**:
  1. Sample edge pixels (top, bottom, lateral borders) of adjacent panels in the background.
  2. Interpolate reader background color to match sampled edge colors smoothly.
- **Affected Modules**: `app` (reader UI).
- **Verification**: Webtoon background matches panel margins seamlessly on dark and light themes.

#### Phase 4.3: Automatic Whitespace & Margin Trimming
- **Goal**: Maximize readable screen real estate on mobile devices.
- **Tasks**:
  1. Implement an optional canvas crop filter detecting uniform blank margins (top/bottom/lateral).
  2. Zoom viewport dynamically to display content panels edge-to-edge.
- **Affected Modules**: `app` (reader UI).
- **Verification**: Scans with 50px+ white margins are automatically cropped to content boundaries when enabled.

---

### Track 5 — Dynamic In-App Extension Engine (Futon Model)

#### Phase 5.1: App-Private Sandbox Storage for Extensions
- **Goal**: Prepare a secure sandbox for runtime extension loading without OS package installer prompts.
- **Tasks**:
  1. Configure internal directory (`context.noBackupFilesDir/extensions/`) with strict app-private permissions.
  2. Implement checksum and signature verification for downloaded extension packages.
- **Affected Modules**: `app`, `core:common`.
- **Verification**: Verified extension APKs/DEX files persist securely in the private sandbox.

#### Phase 5.2: Runtime Classloading via `DexClassLoader`
- **Goal**: Load extension code dynamically at runtime.
- **Tasks**:
  1. Implement `DynamicExtensionLoader` utilizing Android's `DexClassLoader`.
  2. Dynamically bind instantiated extension objects to `:source-api` interfaces (`HttpSource`, `CatalogueSource`).
- **Affected Modules**: `app`, `source-api`.
- **Verification**: Extension sources load, browse, and return search results without OS-level package installation.

#### Phase 5.3: Silent In-App Extension Installer & Updater
- **Goal**: Provide a frictionless installation and update user experience.
- **Tasks**:
  1. Replace `ExtensionInstallService` system package installation flows with silent sandbox writes.
  2. Provide one-tap "Update All" that downloads, validates, and reloads extensions in memory without system dialogs.
- **Affected Modules**: `app`.
- **Verification**: Installing 10 extensions occurs sequentially in the background with zero system confirmation dialogs.

#### Phase 5.4: Decoupled & Built-In Catalog Parsers (Futon Architecture)
- **Goal**: Support instant out-of-the-box manga reading without mandatory external repository configuration.
- **Tasks**:
  1. Build a parser abstraction layer compatible with lightweight decoupled parser bundles (inspired by `futon-parsers`).
  2. Provide core bundled sources with over-the-air update capability.
- **Affected Modules**: `source-api`, `app`.
- **Verification**: Fresh install allows searching and reading popular public sources immediately upon first launch.

---

### Track 6 — Event-Sourced Git-Backed Sync Engine

#### Phase 6.1: Event Journal Schema & Domain Models
- **Goal**: Define the event-sourced synchronization data model.
- **Tasks**:
  1. Create immutable event schemas (`journal.jsonl`): `CHAPTER_READ`, `MANGA_FAVORITED`, `CATEGORY_CHANGED`, `PROGRESS_UPDATED`.
  2. Implement deterministic JSON serialization with UUIDs, logical timestamps, and vector clocks.
- **Affected Modules**: `domain`, `core:common`.
- **Verification**: Unit tests confirm bidirectional serialization and deserialization of all event types.

#### Phase 6.2: Local WAL Mutation Recorder
- **Goal**: Record all state changes in an append-only journal.
- **Tasks**:
  1. Intercept repository updates (library mutations, read progress, favorites) and append corresponding event records to local `journal.jsonl`.
  2. Implement fast compaction routine to merge redundant history periodically.
- **Affected Modules**: `data`, `domain`.
- **Verification**: Every user action in the app creates a verifiable append in the local journal file.

#### Phase 6.3: Pure-Java JGit Adapter
- **Goal**: Provide native Git connectivity without external dependencies.
- **Tasks**:
  1. Add `org.eclipse.jgit` dependency to `data`.
  2. Implement `GitSyncAdapter` supporting clone, fetch, commit, and push over HTTPS with Personal Access Tokens (PAT).
  3. Support GitHub, GitLab, and self-hosted Gitea/Forgejo endpoints.
- **Affected Modules**: `data`, `app`.
- **Verification**: Successfully commits and pushes local journal commits to a private remote Git repository.

#### Phase 6.4: Two-Way Replay & Conflict Resolution Protocol
- **Goal**: Ensure zero data loss across concurrent devices.
- **Tasks**:
  1. Pull remote commits and replay unseen journal events sequentially into local SQLite database.
  2. Rebase uncommitted local events onto remote HEAD with deterministic last-write-wins / merge resolution rules.
- **Affected Modules**: `domain`, `data`.
- **Verification**: Simultaneous reading progress on two independent devices merges without conflicts or lost progress.

#### Phase 6.5: Secondary Cloud & WebDAV Adapters
- **Goal**: Provide alternative cloud storage sync options for non-Git users.
- **Tasks**:
  1. Implement ETag-based optimistic concurrency adapters for Google Drive and WebDAV.
  2. Sync the delta `journal.jsonl` across selected cloud endpoints.
- **Affected Modules**: `data`, `app`.
- **Verification**: Sync completes successfully against Nextcloud / WebDAV endpoints.

---

### Track 7 — Access, Anti-Censorship & Networking

#### Phase 7.1: TLS `ClientHello` Packet Fragmentation (SNI DPI Bypass)
- **Goal**: Bypass ISP Deep Packet Inspection without requiring VPN overhead.
- **Tasks**:
  1. Implement a custom OkHttp `SocketFactory` that fragments the TLS `ClientHello` packet across multiple TCP segments.
  2. Split Server Name Indication (SNI) payloads to defeat DPI pattern matchers.
  3. Add toggle in Advanced Network Settings.
- **Affected Modules**: `core:common`, `app`.
- **Verification**: Verified TCP handshake packet fragmentation using network capture utilities.

#### Phase 7.2: Headless Automated Cloudflare Solver
- **Goal**: Seamlessly resolve Cloudflare Turnstile challenges without interrupting the user.
- **Tasks**:
  1. Implement an off-screen, headless `WebView` evaluator triggered on HTTP 403/503 Cloudflare challenges.
  2. Extract valid `cf_clearance` and security cookies upon challenge resolution and inject them directly into OkHttp's `CookieJar`.
  3. Automatically retry failed requests seamlessly.
- **Affected Modules**: `core:common`, `app`.
- **Verification**: Blocked source requests succeed automatically in the background without user intervention.

#### Phase 7.3: Chromium Cronet Network Transport
- **Goal**: Boost network throughput with modern transport protocols.
- **Tasks**:
  1. Integrate Google Play Services / Chromium Cronet library.
  2. Configure OkHttp Cronet transport engine with native HTTP/3 and QUIC protocol support.
- **Affected Modules**: `core:common`, `data`.
- **Verification**: Chapter download benchmarks show reduced latency and improved multi-connection throughput.

---

### Track 8 — Discovery, Theming & Release Optimization

#### Phase 8.1: Discovery Hub ("Random Manga" & Trending)
- **Goal**: Enhance browse and discovery capabilities (inspired by Futon).
- **Tasks**:
  1. Add "Discover" screen section featuring a "Random Manga" roulette from installed catalogs.
  2. Add unified cross-source trending and genre tag filters.
- **Affected Modules**: `app` (browse presentation).
- **Verification**: "Random Manga" navigates to an unexpected title; trending feeds load responsively.

#### Phase 8.2: Pure Dynamic Material You Theming
- **Goal**: Deliver a cohesive, modern visual experience on Android 12+.
- **Tasks**:
  1. Deepen Material You dynamic color scheme integration (`dynamicLightColorScheme` / `dynamicDarkColorScheme`).
  2. Add high-contrast OLED black mode and customized surface tone elevation.
- **Affected Modules**: `presentation-core`, `app`.
- **Verification**: UI palette responds dynamically and instantly to OS wallpaper accent shifts.

#### Phase 8.3: Macrobenchmark Baseline Profiles & AOT Optimization
- **Goal**: Guarantee instantaneous cold starts and stutter-free scrolling.
- **Tasks**:
  1. Write Macrobenchmark tests in `:baseline-profile` covering cold start, library scrolling, and chapter switching.
  2. Generate compiled DEX rules directly into `app/src/main/baselineProfiles/`.
- **Affected Modules**: `baseline-profile`, `app`.
- **Verification**: Cold startup time under 400ms on reference mid-tier devices.

#### Phase 8.4: Streamlined CI/CD & Automated Release Packaging
- **Goal**: Ensure continuous quality verification and streamlined releases.
- **Tasks**:
  1. Refactor GitHub Actions to execute Spotless checks, unit tests, and ABI-split APK builds on pull requests.
  2. Automate release signing and publishing of ABI-split APKs to GitHub Releases.
- **Affected Modules**: `.github/workflows`, `scripts`.
- **Verification**: Push to release branch automatically produces verified, signed release artifacts.

---

### Track 9 — On-Device AI Upscaling (Stretch Goal)

#### Phase 9.1: Tencent NCNN & Mobile Vulkan Runtime
- **Goal**: Set up mobile neural network compute infrastructure.
- **Tasks**:
  1. Import Tencent NCNN native C++ libraries with Vulkan acceleration enabled.
  2. Build JNI bridge between Kotlin reader pipeline and NCNN tensor operations.
- **Affected Modules**: `core:common`, `app`.
- **Verification**: NCNN runtime initializes Vulkan GPU device cleanly without native memory leaks.

#### Phase 9.2: Waifu2x / Real-CUGAN On-Device Inference
- **Goal**: Provide real-time on-device super-resolution for low-quality manga scans.
- **Tasks**:
  1. Package lightweight quantized Waifu2x/Real-CUGAN 2x models.
  2. Execute inference on selected pages in background coroutines without dropping reader scroll frames.
- **Affected Modules**: `app`.
- **Verification**: Low-resolution scan is upscaled 2x with sharpened line-art and no UI hitching.
