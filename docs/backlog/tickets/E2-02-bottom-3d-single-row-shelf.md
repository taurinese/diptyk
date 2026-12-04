---
id: E2-02
epic: E2
epic_title: Single-Row 3D Shelf & Library
milestone: v0.1.0
priority: P0
size: M
type: feature
status: Todo
depends_on: [E1-02, E2-01]
implements: [FR-003, FR-004]
issue: 4
---

# E2-02 — Render single-row centered 3D walnut shelf on Display 4

## Context
Brings the validated single-row smoked-walnut 3D shelf onto the AYN Thor's bottom screen (`1240×1080`) with authentic per-console case dimensions, centered active selection, smooth swipe/D-Pad scroll, and 360° box inspection—zero top chrome.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/ui/BottomShelfView.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/ui/FilamentShelfRenderer.kt`
- Create: `app/src/main/assets/models/{shelf.glb,case_dvd.glb,case_switch.glb,case_3ds.glb,case_ps1.glb,case_snes.glb}`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/BottomPresentation.kt`

## Interfaces
- Consumes: `List<GameEntry>` from `RomScanner`, `CoverCache` local URIs, `Odin Controller` D-Pad/Stick/Y events
- Produces: `BottomShelfView.setGames(games)`, callbacks `onFocusGame(game)`, `onLaunchGame(game)`

## Acceptance Criteria
- [ ] Single-row 3D walnut shelf renders full-bleed at `1240×1080` with active game centered — Verify: device: `adb.exe shell screencap -d 4` shows centered 3D case with zero top labels
- [ ] Case proportions switch accurately between GC/PS2 DVD, Switch slim red spine, 3DS white square, PS1 jewel case, and SNES landscape box — Verify: `./gradlew testDebugUnitTest --tests "*CaseFormatTest"` → `BUILD SUCCESSFUL`
- [ ] Tapping active box or pressing `Y` enters 360° drag/right-stick inspection and `B` returns it to shelf — Verify: manual device check on AYN Thor (60+ FPS, no flicker)

## Not in scope
- Multi-row shelf view or custom back-cover scraping.

## Review Focus
- Ensure WebGL/GPU context pauses cleanly when an emulator launches in the foreground to free RAM/GPU.

## Log
