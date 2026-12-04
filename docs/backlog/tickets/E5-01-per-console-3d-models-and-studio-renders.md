---
id: E5-01
epic: E5
epic_title: Brand-Grouped 3D Console Carousel
milestone: v0.2.0
priority: P1
size: M
type: feature
status: Todo
depends_on: [E3-02]
implements: [FR-002]
---

# E5-01 — Dedicated 3D console .glb models & Cycles studio renders for all 18 systems

## Context
Every emulated system on the AYN Thor (18 systems across Nintendo, Sony, and Sega) should have its own dedicated 3D hardware `.glb` model for the bottom-screen 3D carousel AND its own dedicated Blender Cycles studio WebP renders (`tv`, `shelf`, `pc`) for Display `0`, eliminating generic studio fallbacks.

## Files
- Create: `app/src/main/assets/models/consoles/{gc,wii,switch,n3ds,nds,snes,nes,n64,gba,gbc,gb,ps2,psx,psp,psvita,dreamcast,megadrive,saturn}.glb`
- Create: `app/src/main/assets/studio/{wii,nds,psp,psvita,dreamcast,nes,gba,gbc,gb,n64,megadrive,saturn}_{tv,shelf,pc}.webp`
- Modify: `app/src/main/java/dev/diptyk/launcher/library/SystemRegistry.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/ui/AllConsoleAssetsTest.kt`

## Interfaces
- Consumes: `SystemRegistry.all` (18 emulated systems across Nintendo, Sony, Sega)
- Produces: `SystemSpec.consoleModelAsset` (`.glb` path) and 54 bundled WebP studio assets (`18 × 3` lighting states)

## Acceptance Criteria
- [ ] All 18 emulated systems have a valid bundled `.glb` console model (< 150 KB each) and all 3 lighting-state WebP studio assets (< 250 KB each, total studio WebP < 3 MB) — Verify: `./gradlew testDebugUnitTest --tests "*AllConsoleAssetsTest"` → `BUILD SUCCESSFUL`
- [ ] Selecting any of the 18 systems on AYN Thor displays its own unique console hardware on Display `0` without falling back to `gc` or `switch` — Verify: device check across Nintendo/Sony/Sega systems confirms distinct studio visuals

## Not in scope
- Non-emulated brands (e.g. Microsoft Xbox).

## Review Focus
- Keep total bundled `.glb` + `.webp` assets lean so APK build and startup stay fast.

## Log
