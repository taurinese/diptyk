---
id: E1-02
epic: E1
epic_title: Dual-Screen Walking Skeleton
milestone: v0.1.0
priority: P0
size: S
type: feature
status: Todo
depends_on: [E1-01]
implements: [FR-002]
issue: null
---

# E1-02 — Top-screen Cycles studio with 3 lighting focus states

## Context
Renders the dark minimalist 3D studio on Display `0` using the Blender Cycles lighting-state renders (`tv`, `shelf`, `pc`) with smooth cross-fades and tap/gamepad zone switching—zero floating UI labels.

## Files
- Create: `app/src/main/assets/studio/gc_tv.webp`, `gc_shelf.webp`, `gc_pc.webp`
- Create: `app/src/main/java/dev/diptyk/launcher/ui/TopStudioView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`

## Interfaces
- Consumes: `LauncherState.activeZone` (`TV | SHELF | PC`), `LauncherState.activeConsoleId`
- Produces: `TopStudioView.render(consoleId, zone)` + hit-zone callbacks `onSelectZone(zone)`

## Acceptance Criteria
- [ ] Tapping TV, Wall Shelf, or Laptop on Display `0` updates `LauncherState.activeZone` and cross-fades the lighting render smoothly — Verify: device: `adb.exe shell screencap -d 0` confirms each of the 3 lighting states renders full-bleed 1920×1080
- [ ] `L1`/`R1` on `Odin Controller` cycles active zone cleanly — Verify: `./gradlew testDebugUnitTest --tests "*ZoneInputTest"` → `BUILD SUCCESSFUL`

## Not in scope
- Other console studio renders (handled in `E3-02`).

## Review Focus
- Avoid bitmap OOM by decoding WebP assets at display resolution and recycling unused transitions.

## Log
