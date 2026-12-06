# Project: Artium v1.0.0 (Android Native)

## Project Identity & Release Policy
- **App Name**: Artium (아르티움) — Slogan: `Learn. Practice. Create.` / `배움에서 창작까지.`
- **Package (`applicationId`)**: `com.pashkite.artium` (frozen before first build)
- **Repository**: `https://github.com/pashkite/art` (public push of verified results explicitly approved by user in `ORIGINAL_REQUEST.md:5`)
- **Platform**: Android Native (Kotlin, Jetpack Compose, Material 3), Korean default, offline-first, zero ads/accounts/subscriptions
- **Target Devices**: Galaxy S26 Ultra, Galaxy Tab S9 Ultra (primary) + general Android phones/tablets
- **Honest Release Policy**: Physical S-Pen verification on Galaxy S26 Ultra / Tab S9 Ultra cannot be substituted by emulator/JVM tests; cloud-verified builds MUST be labeled `1.0.0-rc` with an explicit real-device verification checklist (`docs/KNOWN_ISSUES.md`, `docs/TEST_REPORT.md`).
- **Conflict Precedence (`AGENTS.md`)**: (1) User data preservation > (2) Offline capability > (3) Copyright & license compliance > (4) Honest evaluation criteria.

## Environment & Build Pipeline (Verified in Step 0 Survey)
- **DevBox Constraint**: Local DNS resolves ONLY `github.com` and `api.github.com` (`repo1.maven.org`, `dl.google.com`, `services.gradle.org` are unreachable). No `/dev/kvm`. Local SDK has OpenJDK 21, Android SDK platforms 34/35/36, build-tools 35.0.0, platform-tools 37.0.1.
- **Primary CI & Build Runner**: GitHub Actions (`ubuntu-latest`, `pashkite/art`, ADMIN access via `gh`, Actions enabled). Every milestone verifies builds/tests via GitHub Actions CI (`./gradlew --no-daemon lintDebug testDebugUnitTest assembleDebug` + content validator + APK SHA256).
- **Optional Local Offline Bridge**: Milestone 1 will also configure a `workflow_dispatch` cache-export job so DevBox workers can optionally pull a Gradle offline cache via `gh run download` and run `./gradlew --offline` locally when redirect hosts allow.
- **Pinned Toolchain (`gradle/libs.versions.toml`)**:
  - JDK 21, Gradle Wrapper `8.11.1`, AGP `8.10.1`, Kotlin `2.1.21`, KSP `2.1.21-2.0.1`
  - `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35`, `buildToolsVersion = "35.0.0"`
  - Compose BOM `2025.05.00`, Navigation/Lifecycle `2.9.0`, Room `2.7.2`, DataStore `1.1.7`, Hilt `2.56.2` (KSP), Coroutines `1.10.2`, Serialization `1.8.1`, Coil `3.2.0`, OkHttp `4.12.0`, Retrofit `2.11.0`, AndroidX Ink `1.0.0`, MediaCodec+MediaMuxer + Media3 `1.6.1`, OpenGL ES 2.0/EGL (timelapse encoder only), Blender 5.3 `bpy` (build-time mannequin mesh, ADR-0006), JUnit `4.13.2`, Robolectric `4.14.1`, Truth `1.4.4`, Turbine `1.2.0`.
  - Compose BOM `2025.05.00`, Navigation/Lifecycle `2.9.0`, Room `2.7.2`, DataStore `1.1.7`, Hilt `2.56.2` (KSP), Coroutines `1.10.2`, Serialization `1.8.1`, Coil `3.2.0`, OkHttp `4.12.0`, Retrofit `2.11.0`, AndroidX Ink `1.0.0`, MediaCodec+MediaMuxer + Media3 `1.6.1`, OpenGL ES/EGL (timelapse encoder input only), JUnit `4.13.2`, Robolectric `4.14.1`, Truth `1.4.4`, Turbine `1.2.0`.

## Architecture
Unidirectional multi-module Android Clean Architecture (11 Gradle modules per `PRODUCT_SPEC.md:95`):
```
:app (Single-Activity Compose shell, 5-tab NavHost, Hilt DI wiring)
 ├── :feature:learning  (Onboarding, Diagnosis, UI01–UI04)
 ├── :feature:practice  (UI05, Croquis UI07–UI09, Copy UI10, 3D UI14, Paper Sketch)
 ├── :feature:library   (UI11–UI13, Wikimedia/Pexels/SAF/Share, Multi-Ref Board B11)
 ├── :feature:studio    (UI06 Drawing, UI17 Gallery, UI20 Webtoon/Animation, Timelapse)
 ├── :feature:review    (UI15 Critique/AI, UI16 Records/Progress)
 └── :feature:settings  (UI18 Settings, UI19 SAF Backup/Restore)
        │ (all feature modules depend ONLY on core:* interfaces — NEVER directly on Room DAOs or other feature modules)
        ▼
 ├── :core:drawing  (Hybrid Ink+Canvas engine, typed layers, vector/raster/fill/deform, Command Journal, .artium/PSD codec, Timelapse renderer & MP4 encoder)
 ├── :core:content  (300 lessons / 600 exercises bundled JSON & vector/SVG/stroke-demo assets, Content Validator, Objective Geometric Evaluator, Mastery/Spaced Repetition)
 ├── :core:data     (Room DB 14 entities + DAOs + migrations, DataStore Settings, Repositories, Android Keystore, 30-day Trash, SAF Backup/Restore engine)
 └── :core:model    (Pure Kotlin domain models, IDs, Serialization contracts, Unified Command Journal types, ExerciseSessionContract, Repository interfaces)
```

## Code Layout & Exclusive File Ownership
To enable conflict-free parallel execution, each milestone owns distinct paths:
- **M1 (Foundation)**: `.gitignore`, `.github/workflows/*`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/*`, `gradlew`, `app/*` (shell), `core/model/*`, `core/data/*`, initial `docs/*`.
- **M2 (Studio & Drawing)**: `core/drawing/*`, `feature/studio/*`.
- **M3 (Curriculum & Learning)**: `core/content/*`, `feature/learning/*`, `tools/content_validator/*`.
- **M4 (Practice, Croquis & 3D)**: `feature/practice/*`.
- **M5 (Library, AI, Review & Settings)**: `feature/library/*`, `feature/review/*`, `feature/settings/*`.
- **M6 (Integration & Release)**: `app/*` (final wiring & navigation deep links), final `docs/*`, `CHANGELOG.md`, `THIRD_PARTY_NOTICES.md`, `README.md`.
- **E2E Testing Track**: `TEST_INFRA.md`, `TEST_READY.md`, `e2e-tests/*` (or `app/src/test/java/com/pashkite/artium/e2e/*` — opaque-box requirement-driven test suite).

> **Metadata Rule**: `.agents/teamwork/` holds ONLY agent metadata (NEVER source code, tests, or data files).

## Feature Inventory
Every Survey feature from `PRODUCT_SPEC.md`, `STUDIO_SPEC.md` (S01–S19, T01–T08), `BENCHMARK.md` (B01–B20), `CURRICULUM.md` (C01–C08), `AGENTS.md`, and `ORIGINAL_REQUEST.md` is assigned to a milestone (none unassigned):

| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| F01 | App Identity, Package & Honest RC Versioning | `com.pashkite.artium`, Korean default, offline-first, `1.0.0-rc` labeling when physical S-Pen unverified | M1, M6 | PRODUCT_SPEC:5,8; AGENTS:2,8 |
| F02 | Dev Env, Gradle Multi-Module Skeleton & GitHub Actions CI | 11 Gradle modules, `libs.versions.toml`, `.gitignore`, CI lint/unit/APK/SHA256, optional offline cache export | M1 | ORIGINAL_REQUEST §4,9; explorer_env_git |
| F03 | Core Domain Models & Repository Interfaces | Shared UUID models, `ExerciseSessionContract`, Unified Command Journal schema, repo interfaces | M1 | PRODUCT_SPEC:95-96; STUDIO_SPEC:15 |
| F04 | Local-First Room DB (14 Entities), DataStore & Trash | 14 Room tables + migrations + indices + FK, DataStore Settings, Keystore secrets, 30-day soft-delete trash | M1 | PRODUCT_SPEC:96 |
| F05 | 5-Tab Material 3 Adaptive Shell | Single-Activity NavHost (홈/학습/연습/자료/기록 + Settings), Light/Dark, Indigo accent, WindowSizeClass, accessibility | M1, M6 | PRODUCT_SPEC:25,49 |
| F06 | Hybrid Stylus & Drawing Engine | Jetpack Ink + deterministic Canvas, doc coords, raw stylus telemetry, predicted separation, cancel handling, S-Pen-only, pressure curve, stabilization 0–100 (raw preserved) | M2 | PRODUCT_SPEC:52-53; B08 |
| F07 | Typed Layer System & Composition | Raster/Vector/Reference/Text/Group layers, >=16 layers, Alpha Lock, Clipping, Layer Mask, 5 blend modes (Normal/Multiply/Screen/Overlay/Add), tiled rendering | M2 | PRODUCT_SPEC:55; S05-S06; B14,B16 |
| F08 | Editable Vector Lineart & Intersection Eraser | Control point/curve/width/color editing, whole/partial/erase-to-intersection, 1-tap "Add Raster Layer" helper | M2 | S05,S07-S08; B14 |
| F09 | Pro Brushes, Painterly Mixing & Palettes | Pencil/Ink/Brush/Marker/Airbrush/Texture/Watercolor-style/Oil-style, smudge/mixing, per-brush params & presets, Eyedropper, custom palettes | M2 | PRODUCT_SPEC:54; S12,S15; B17,B20 |
| F10 | Smart Fill, Selection, Transform, Liquify/Mesh & Color Adjust | Ref-layer smart fill (tolerance/gap-close/expand/preview), lasso fill, rect/ellipse/lasso/wand select, transform/crop/resize, mesh warp, basic push liquify, non-destructive HSB/Levels | M2 | S09-S11,S14; B15-B16 |
| F11 | Assistants & Expandable Sketchboard | Shape auto-correction (raw preserved for eval), symmetry/1-2-3pt perspective rulers, grids; coordinate-based Expandable Sketchboard (zoom-to-fit, origin, region PNG export) | M2 | PRODUCT_SPEC:56; S13,S16; B08,B18 |
| F12 | Undo/Redo, Auto-Save & Versioned Recovery Checkpoints | >=100-step Undo/Redo, <=2s auto-save + exit flush, atomic swap + journal, >=5 recovery checkpoints + manual pin + copy-on-restore (B07) | M2 | PRODUCT_SPEC:57; B07 |
| F13 | `.artium` Format & File Exchange (PNG/JPEG/WebP/PSD) | `.artium` ZIP (anti-zip-slip, checksums), PNG/JPEG/WebP, basic PSD raster read/write with unsupported-element warning, brush/palette export | M2 | PRODUCT_SPEC:58; S19; B20 |
| F14 | Edit-Log Timelapse & Streaming MP4 Export (T01–T08) | Command-log recording, 512MB budget + safe pause, canvas-only privacy renderer (ref excluded), in-project playback/bookmarks, streaming H.264 MP4 (720p/1080p mandatory, 4K conditional, >=1s final hold, zero watermark) | M2 | STUDIO_SPEC T01–T08; B13 |
| F15 | Webtoon & Frame-by-Frame Animation (UI20) | Panels, clipping, procedural screentones, Korean speech bubbles + tails, vertical scroll/sliced export; >=24-frame animation, onion skin, 1–24fps, PNG seq/GIF/MP4 export (separate from Timelapse) | M2 | PRODUCT_SPEC:47,71; S17-S18; B19 |
| F16 | Studio UX (Beginner/Advanced, Focus, Ergonomics) | UI06/UI17/UI20, instant Beginner/Advanced toggle preserving canvas, Focus mode, 2/3-finger Undo/Redo, left-hand mirror, menu depth <=1 | M2 | S01-S04; B06 |
| F17 | 300-Lesson / >=600-Exercise Curriculum & Visual Assets | All 20 tracks × 15 lessons (`F01-01`..`A05-15`), `-G`/`-I` exercises, Korean theory/why/review, >=3 step diagrams + >=1 mistake diagram + playable vector stroke demo (B04) per lesson, 100% offline | M3 | CURRICULUM C01-C08; PRODUCT_SPEC:20; B04 |
| F18 | Automated Build-Time Content Validator | Validates 300 IDs, >=600 distinct exercises, asset hashes/licenses, Korean completeness, prerequisite DAG acyclicity, near-duplicate detection | M3 | CURRICULUM C05; PRODUCT_SPEC:129 |
| F19 | Objective Geometric Evaluation & Level Diagnosis | Doc-space uniform arc-length sampling on raw strokes, line/circle/ellipse/curve/VP/pressure formulas, anti-cheat checks, optional 6-task diagnosis (no single art score, no numeric score on free drawing) | M3 | PRODUCT_SPEC:18,90; B02; C07 |
| F20 | Skill Mastery, Spaced Repetition & Learning UI (UI01–UI04) | Onboarding, UI01 Home daily routine, UI02 free-nav searchable 20-track map (no locks), UI03 lesson detail + stroke demo player, UI04 3-level guided/independent practice, 5-level mastery, 1/3/7/14d review (no streak penalty) | M3 | PRODUCT_SPEC:17,19,21-22,26-30; B01,B02,B05 |
| F21 | Croquis Timer, Staged Classes & Offline Pool (UI07–UI09) | Timers + 15m staged class (`30s×6+60s×4+120s×4`), monotonic clock, bg auto-pause, crash recovery, pause never obscures ref, >=100 offline compositions + clothed-default safety filter | M4 | PRODUCT_SPEC:65; B10 |
| F22 | Copy Study (모작, UI10) & Paper Sketch Capture (B03) | Split/overlay, opacity, grid, grayscale, flip, sync zoom, anchors, separate tracing vs independent logs; camera/gallery paper sketch crop/rotate/4-corner perspective + local review | M4 | PRODUCT_SPEC:37,67; B03 |
| F23 | 3D Articulated Mannequin with Hand/Finger Rig (UI14) | Pure-Kotlin articulated skeleton (body + finger joints per B09), limits & axes, Blender-built skinned mesh + software renderer (ADR-0006), orbit/pan/zoom, views, ortho/persp, lighting, floor/shadow, ~20 presets, save/load, PNG export | M4 | PRODUCT_SPEC:41,69; B09 |
| F23 | 3D Articulated Mannequin with Hand/Finger Rig (UI14) | Pure-Kotlin articulated skeleton (body + finger joints per B09), limits & axes, software z-buffer renderer (ADR-0005), orbit/pan/zoom, views, ortho/persp, lighting, floor/shadow, ~20 presets, save/load, PNG export | M4 | PRODUCT_SPEC:41,69; B09 |
| F24 | Practice Hub (UI05), Perspective & Color Exercises | UI05 practice menu integrating croquis, copy, 3D, perspective drills, color/value drills | M4 | PRODUCT_SPEC:31,71 |
| F25 | External Reference Providers, Security & >=100 Curated Links (UI11–UI13) | Wikimedia Commons (`imageinfo`, PD/CC0/CC BY/BY-SA), optional user-key Pexels, curated link-only providers (>=100 links), SAF/Share/URL/PDF import, SSRF/MIME/size/EXIF/JS security, 500MB cache, 429 backoff | M5 | PRODUCT_SPEC:74-87 |
| F26 | Multi-Reference Board (PureRef-Style, B11) | Multiple images/notes/links on saved board, move/scale/rotate/grayscale/opacity, offline reopen, collapsible studio panel, source/license metadata | M5 | BENCHMARK B11 |
| F27 | Critique, Optional AI (Default OFF) & Records (UI15–UI16) | Local checklist & anchor rubric; Optional AI (default OFF, Keystore key, consent+preview, EXIF-stripped downscale, 10/day cap, strict JSON schema, local fallback, external share prompt); UI16 records/stats | M5 | PRODUCT_SPEC:42-43,91-92 |
| F28 | Settings & SAF Backup/Restore (UI18–UI19) | Full settings UI, cache/trash controls, SAF ZIP backup (excludes secrets), transactional restore (staging/hash/space/conflict preview `keep both`/`merge`/`replace`/rollback/future-schema rejection) | M5 | PRODUCT_SPEC:45-46,97 |
| F29 | Full Integration, E2E Tiers 1–4, Tier 5 Hardening & Release Docs | Complete `:app` wiring, 100% E2E pass (Tiers 1–4), Tier-5 adversarial hardening, all 12 required docs (`REQUIREMENTS_TRACEABILITY.md`, `TEST_REPORT.md`, `KNOWN_ISSUES.md`, `CONTENT_SOURCES.md`, etc.), installable `1.0.0-rc` APK + SHA256 | M6 | PRODUCT_SPEC §8-9; B12; ORIGINAL_REQUEST §10-11 |
| F30 | Opaque-Box E2E Test Suite (Tiers 1–4) | Independent requirement-driven E2E test infrastructure (`TEST_INFRA.md`), Tier 1–4 test suites, `TEST_READY.md` | E2E Track | Project Pattern Dual Track |

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| M1 | Foundation, CI, Skeleton & Core Contracts | `.gitignore`, GitHub Actions CI, 11 Gradle modules, `com.pashkite.artium`, `:core:model`, `:core:data` (Room 14 tables, DataStore, Keystore, SAF backup engine), `:app` 5-tab M3 shell, initial `docs/` | none | DONE (`94304e6`, CI `46151534752`) |
| M2 | Professional Drawing Engine, Studio, Timelapse & Webtoon/Anim | `:core:drawing` + `:feature:studio` (S01–S19, T01–T08, B06–B08, B13–B20, UI06/17/20) | M1 | IN_PROGRESS |
| M3 | 300-Lesson Curriculum, 600 Exercises, Validator & Learning | `:core:content` + `:feature:learning` (C01–C08, B01–B02, B04–B05, UI01–UI04, Content Validator, Objective Eval) | M1 | IN_PROGRESS |
| M4 | Practice Modes — Croquis, Copy Study, 3D Mannequin & Paper Sketch | `:feature:practice` (B03, B09, B10, UI05/07–10/14) | M1 | IN_PROGRESS |
| M5 | External Library, Multi-Ref Board, AI/Critique, Records & Settings | `:feature:library` + `:feature:review` + `:feature:settings` (B11–B12, UI11–13/15–16/18–19) | M1 | IN_PROGRESS |
| E2E | E2E Testing Track (Opaque-Box Suite, Tiers 1–4) | `TEST_INFRA.md`, Tiers 1–4 opaque-box tests covering F01–F29, `TEST_READY.md` | M1 | IN_PROGRESS |
| M6 | Final Integration, E2E Pass (Tiers 1–4), Tier 5 Hardening & Release | `:app` final wiring, E2E Tiers 1–4 pass, Tier 5 adversarial hardening, 12 docs, `1.0.0-rc` APK + SHA256 + GitHub push | M2, M3, M4, M5, E2E | PLANNED |

## Interface Contracts

### `:core:model` ↔ All Modules
- Package prefix: `com.pashkite.artium.core.model`
- Stable IDs: `UUID` strings for user entities; fixed curriculum IDs `F01-01`..`A05-15` and `<lessonId>-G` / `<lessonId>-I`.
- Timestamps: `epochMillis: Long` (UTC) + local date helper for daily grouping.
- **Unified Document Command Journal (`DocumentCommand`)**: Sealed hierarchy (`AddStroke`, `EraseStroke`, `EditVectorControlPoint`, `FloodFill`, `AddLayer`, `DeleteLayer`, `ReorderLayer`, `UpdateLayerProps`, `MergeLayers`, `TransformSelection`, `LiquifyPush`, `MeshWarp`, `ColorAdjust`, `CheckpointMarker`, `UndoMarker`, `RedoMarker`) with `sequenceId: Long`, `timestampMs: Long`, `brushVersion: Int`, `prngSeed: Long`, `layerId: String`, `isPrivateOrReference: Boolean`.
- **Dual Stroke Model (`StrokeRecord`)**: Retains `rawPoints: List<RawStylusPoint>` (`x, y, t, pressure, tilt, orientation, toolType`) AND `renderedPoints: List<Vec2>` so stabilization/auto-correction never destroys raw evaluation inputs.
- **ExerciseSessionContract**: `lessonId`, `exerciseId`, `kind (GUIDED|INDEPENDENT)`, `guideLevel (FULL|KEY_POINTS|NONE)`, `guideSpecJson`, `referenceAssetIds`, `demoStrokeAssetId`, `evaluationPolicy (OBJECTIVE|RUBRIC_ONLY)`.

### `:core:data` ↔ Feature Modules
- Package prefix: `com.pashkite.artium.core.data`
- Feature modules depend ONLY on repository interfaces (`ProjectRepository`, `CurriculumRepository`, `PracticeRepository`, `AssetRepository`, `ReferenceBoardRepository`, `FeedbackRepository`, `SettingsRepository`, `BackupRepository`) — NEVER directly on Room DAOs.
- `SecretStore` (Android Keystore) stores optional user API keys; `BackupRepository` explicitly strips all secrets from SAF ZIP backups.

### `:core:drawing` ↔ `:feature:studio` & `:feature:learning` & `:feature:practice`
- `DrawingEngineController`: exposes `StateFlow<CanvasState>`, accepts `DocumentCommand`, supports `renderComposite(excludePrivateAndRef: Boolean): Bitmap`, `saveAtomic()`, `createCheckpoint()`, `exportTimelapseMp4(config: TimelapseExportConfig)`.
- `AnimationTimelineController`: strictly separate from `TimelapseController`; shares only low-level `Mp4VideoEncoder`.

### `:core:content` ↔ `:feature:learning` & `:feature:practice`
- `CurriculumLoader`: loads bundled offline JSONs for all 300 lessons & 600+ exercises with asset hash/schema integrity.
- `ObjectiveEvaluator`: `evaluate(targetSpec: EvaluationTargetSpec, rawStrokes: List<StrokeRecord>): EvaluationResult` (returns `score: Int?`, `rubricJson`, `algorithmVersion`, `flags`).
