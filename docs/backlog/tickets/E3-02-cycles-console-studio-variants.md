---
id: E3-02
epic: E3
epic_title: Console Switcher & Studio Variants
milestone: v0.1.0
priority: P1
size: M
type: feature
status: Todo
depends_on: [E3-01]
implements: [FR-002]
issue: null
---

# E3-02 — Render & bundle Cycles CRT/OLED studio variants for core consoles

## Context
Generates the Blender Cycles studio variants (CRT + PS2 / SNES / PS1 and sleek OLED + Switch / 3DS, × 3 lighting states each) as optimized WebP assets so the top-screen TV and console physically transform when switching systems.

## Files
- Create: `app/src/main/assets/studio/{ps2,snes,psx,switch,n3ds}_{tv,shelf,pc}.webp`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/TopStudioView.kt`

## Interfaces
- Consumes: `LauncherState.activeConsoleId`, `LauncherState.activeZone`
- Produces: WebP asset resolver `StudioAssetResolver.assetPath(consoleId, zone)` with graceful fallback to `gc`

## Acceptance Criteria
- [ ] Every core system (`gc`, `ps2`, `snes`, `psx`, `switch`, `n3ds`) resolves all 3 lighting-state WebP assets (< 250 KB each) — Verify: `./gradlew testDebugUnitTest --tests "*StudioAssetResolverTest"` → `BUILD SUCCESSFUL`
- [ ] Switching between CRT systems (GC/PS2/SNES/PS1) and OLED systems (Switch/3DS) morphs TV & console smoothly on Display `0` — Verify: device check on AYN Thor confirms clean cross-fade with zero flicker

## Not in scope
- Blender `.blend` source files inside the Android APK (kept outside `app/`).

## Review Focus
- Keep total bundled WebP assets under 5 MB so APK size stays lean.

## Log
