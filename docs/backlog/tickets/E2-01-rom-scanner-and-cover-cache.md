---
id: E2-01
epic: E2
epic_title: Single-Row 3D Shelf & Library
milestone: v0.1.0
priority: P0
size: M
type: feature
status: Todo
depends_on: [E1-01]
implements: [FR-005]
issue: null
---

# E2-01 — Scan /sdcard/ROMs and cache official boxart

## Context
Scans `/sdcard/ROMs/<system>/` for supported ROM extensions across all 11 configured emulators and fetches/caches official boxart PNGs (Libretro Thumbnails) locally for offline 3D shelf display.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/library/SystemRegistry.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/library/RomScanner.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/library/CoverCache.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/library/RomScannerTest.kt`

## Interfaces
- Consumes: `/sdcard/ROMs/<system>/` filesystem (requires `MANAGE_EXTERNAL_STORAGE`)
- Produces: `RomScanner.scanAll(): List<GameEntry>`, `CoverCache.resolveCover(game): File?`

## Acceptance Criteria
- [ ] Scanner correctly maps `.rvz`, `.chd`, `.nsp`, `.xci`, `.cci`, `.nds`, `.zip`, `.iso` to their respective `SystemId` — Verify: `./gradlew testDebugUnitTest --tests "*RomScannerTest"` → `BUILD SUCCESSFUL`
- [ ] Covers are cached under app cache dir and served offline on subsequent runs — Verify: `./gradlew testDebugUnitTest --tests "*CoverCacheTest"` → `BUILD SUCCESSFUL`

## Not in scope
- ScreenScraper / SteamGridDB API integration (`v0.2.0`).

## Review Focus
- Skip hidden dotfiles (`._*`), `.sav`, and BIOS files; handle empty ROM folders cleanly.

## Log
