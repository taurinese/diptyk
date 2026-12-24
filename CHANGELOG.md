# Changelog

All notable changes to **dip/tyk** are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Configurable roots, recursive scanning, Room index, local M3U grouping and a nine-slot 3D shelf.
- Global library search, collections, progress, game details, local screenshots and per-console selection.
- Four additional platforms, installed Android games, emulator overrides, session estimates and portable settings backups.
- French and English controls, optional sound and vibration, stick navigation and touch actions.
- Manual release checks for external signing, certificate verification and draft preparation.

### Changed
- Wi-Fi Drop requires an explicit session with a temporary code. Uploads use staging, collision handling and batch refresh.
- Screen swap moves content and controls together. See the [roadmap](docs/ROADMAP.md) for hardware checks and remaining work.

## [0.3.1] — 2026-12-06

### Added
- **Batch Wi-Fi Drop UI** (`E9-01`): multi-file drag-and-drop dropzone (`<input type="file" multiple>`) with sequential upload queue, per-file progress bar, and overall batch progress.
- **Streaming Auto-Unzip for `.zip` ROMs** (`E9-02`): uploaded `.zip` archives are automatically inspected, extracted in streaming chunks (with strict Zip-Slip protection) directly into `/sdcard/ROMs/<system>/` (e.g. `.3ds`/`.cci` → `n3ds/`, `.nds` → `nds/`, `.rvz` → `gc/`), and the temporary `.zip` is deleted automatically (while keeping `psvita` `.zip` archives intact when explicitly targeted).
- **Changelog** (`CHANGELOG.md`): retroactive release notes covering `v0.1.0` through `v0.3.1`.

## [0.3.0] — 2026-12-05

### Added
- **Smart Boxart & Live Cover Pipeline** (`E6-01`, `E6-02`): fuzzy No-Intro/Redump ROM title normalizer, async non-blocking Libretro Thumbnails fetcher, live Filament texture refresh (`refreshCover`), and minimalist procedural fallback boxart generator.
- **Favorites, Recents & Playtime** (`E7-01`, `E7-02`): offline `LibraryMetadataStore`, whisper-quiet shelf filter pills (`TOUS` · `FAVORIS` · `RÉCENTS`, `L2`/`R2`), `X` favorite toggle (`★`), and automatic session playtime tracking on emulator return.
- **Home Launcher, Screen Swap & Auto-Update** (`E8-01`, `E8-02`): Android `CATEGORY_HOME` default launcher support, safe Home back-button handling, persistent Top ↔ Bottom screen-swap preference, and 1-tap GitHub Releases **Auto-Update** button (`AppUpdateChecker` + `FileProvider`).

## [0.2.0] — 2026-12-05

### Added
- **Dedicated 3D Console Hardware & Studios for All 18 Systems** (`E5-01`): 18 beveled Blender `.glb` console models (632 KB total) and 54 Cycles GPU studio WebP renders (`18 × 3` lighting states, 1.7 MB total, zero fallback) across Nintendo, Sony, and Sega.
- **Brand-Grouped 3D Console Carousel** (`E5-02`): horizontal single-row Google Filament 3D console carousel on Display `4` grouped strictly by emulated brand (`Nintendo` · `Sony` · `Sega`), scrollable left/right (`◀▶` / swipe, `L2`/`R2` brand switch) with live Display `0` synchronization.

### Fixed
- **CI Stability**: daemon worker threads in `WifiDropServer` and direct TCP `Socket` port-close probe in `RomExtensionRouterTest`.

## [0.1.0] — 2026-12-04

### Added
- **Dual-Screen Walking Skeleton** (`E1-01`, `E1-02`): simultaneous Android Display `0` (`1920×1080`) + Display `4` (`1240×1080`) `Presentation` host, `Odin Controller` input, and Cycles 3-state studio lighting (`tv` / `shelf` / `pc`).
- **Single-Row 3D Shelf & Library** (`E2-01`, `E2-02`, `E2-03`): `/sdcard/ROMs/` scanner, offline boxart cache, native Google Filament Vulkan PBR 3D smoked-walnut shelf with 6 Blender `.glb` models and 360° inspection, and direct Intent launcher for all 11 emulators.
- **Console Switcher & Core Studio Variants** (`E3-01`, `E3-02`): minimalist console switcher with persistence + 18 core CRT/OLED Cycles WebP studio renders.
- **Laptop Zone (Wi-Fi Drop & Tools)** (`E4-01`, `E4-02`): on-demand embedded streaming HTTP server on `:8080` with extension auto-sort + 1-tap Moonlight, Obtainium, and library rescan actions.

### Fixed
- **Android 13 Package Visibility**: added `<queries>` in `AndroidManifest.xml` for Moonlight, Obtainium, and all 10 emulator packages.
- **Manual Release Publishing**: switched `.github/workflows/release.yml` to `workflow_dispatch` so Git tags freeze milestones cleanly without publishing downloadable APKs automatically.
