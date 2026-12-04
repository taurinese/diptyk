---
id: E5-02
epic: E5
epic_title: Brand-Grouped 3D Console Carousel
milestone: v0.2.0
priority: P1
size: M
type: feature
status: Done
depends_on: [E3-01, E5-01]
implements: [FR-007]
---

# E5-02 — Brand-grouped 3D console carousel on Display 4 (Google Filament)

## Context
Replaces the flat vertical text list in `ConsoleSwitcherView` with a horizontal single-row 3D Google Filament console carousel on Display `4` (`1240×1080`), grouped by emulated brand (`Nintendo`, `Sony`, `Sega`), scrollable left/right like the game boxart shelf, with smooth focus animation and live Display `0` synchronization.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/ui/ConsoleCarouselController.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/ui/FilamentConsoleRenderer.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/library/SystemRegistry.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/ConsoleSwitcherView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/ui/ConsoleCarouselControllerTest.kt`

## Interfaces
- Consumes: `SystemRegistry.byBrand(brand)`, `SystemSpec.consoleModelAsset`, `Odin Controller` (`DPAD_LEFT/RIGHT`, `L2/R2`, `A`, `B`) and touch swipe
- Produces: Synchronized `onSelectConsole(systemId)` updating Display `0` studio render, `ConsolePreferences`, and Display `4` shelf filter

## Acceptance Criteria
- [ ] Consoles are grouped strictly by emulated brand (`Nintendo`, `Sony`, `Sega`), brand switching updates the horizontal carousel cleanly, and left/right scrolling + selection persists `activeConsoleId` — Verify: `./gradlew testDebugUnitTest --tests "*ConsoleCarouselControllerTest"` → `BUILD SUCCESSFUL`
- [ ] Scrolling consoles left/right on Display `4` renders beveled 3D console hardware smoothly in Google Filament and updates Display `0` on selection — Verify: device: `adb shell screencap` on Display `0` and Display `4` confirms 3D console carousel + synchronized studio switch

## Not in scope
- Custom brand ordering or user-imported `.glb` models (`v0.3.0+`).

## Review Focus
- Pause/resume Filament cleanly when switching between `TV` (console carousel) and `SHELF` (game shelf) so only one Filament `Engine` renders at a time.

## Log
