# Architecture — dip/tyk

## Module Boundaries & Directory Layout
- `app/src/main/java/dev/diptyk/launcher/`
  - `display/` — `MainActivity` (top display `0`), `BottomPresentation` (secondary display `4`), display-lifecycle listener
  - `state/` — Shared `LauncherState` (`StateFlow`: active zone `TV|SHELF|PC`, active console, selected game, server status) synchronizing both screens
  - `library/` — ROM filesystem scanner (`/sdcard/ROMs/<system>/`), extension router, boxart cache & Libretro Thumbnails fetcher
  - `launch/` — Explicit Android `Intent` launchers per emulator package (`Dolphin`, `ARMSX2`, `DuckStation`, `PPSSPP`, `Flycast`, `Azahar`, `MelonDS`, `Eden`, `Vita3K`, `RetroArch`, `Moonlight`, `Obtainium`)
  - `wifidrop/` — On-demand embedded HTTP server (streaming multipart upload, extension auto-sort, minimal web drop UI)
  - `ui/` — Top studio host + Bottom 3D shelf host + `Odin Controller` gamepad key/axis mapper
- `app/src/main/assets/` — Bundled Cycles studio renders (`studio/<console>_<state>.webp`) & 3D shelf viewer assets

## Decided Technical Choices (ADRs)
- **ADR-001 — Native Kotlin Dual-Display Shell**: Use Android `DisplayManager` + `Presentation` API in Kotlin so Display `0` (`1920×1080`) and Display `4` (`1240×1080`) run as one synchronized process with direct Android `Intent` launching and native gamepad input. Trade-off: requires Android SDK / Gradle build.
- **ADR-002 — Cycles Renders for Top Studio, Real-Time 3D for Bottom Shelf**: Top screen cross-fades Blender Cycles lighting-state renders (photorealistic grain/shadows at 120 FPS, ~0% GPU load). Bottom screen renders real-time interactive 3D boxes on a smoked-walnut shelf. Trade-off: adding a new console requires rendering its 3 Cycles lighting variants (~15 s in Blender).
- **ADR-003 — On-Demand Embedded HTTP Server for Wi-Fi Drop**: Start an embedded HTTP server (NanoHTTPD / Ktor CIO) only while the Laptop zone is active, streaming uploads directly to `/sdcard/ROMs/` in chunks. Trade-off: transfers pause if user leaves the Wi-Fi Drop screen.

## Simplicity Gate & Constraints
- Target hardware: **AYN Thor** (Snapdragon 8 Gen 2 / Adreno 740, Android 13, Display `0` 1920×1080 120 Hz, Display `4` 1240×1080 120 Hz, `Odin Controller` VID `0x2020` PID `0x0111`).
- Offline-first: launcher must work 100% offline once covers are cached.
- No abstraction layers without ≥ 2 concrete callers.

## Open Questions
- **OQ-001**: Bottom 3D engine for `v0.1.0` — embedded WebGL2/Three.js (reuse validated prototype, fastest delivery) vs Google Filament (native Vulkan, heavier setup). *Decide before `E2-01`.*
- **OQ-002**: Cover scraper fallback when a ROM filename doesn't match Libretro No-Intro naming (fuzzy match vs ScreenScraper API key in `v0.2.0`).
