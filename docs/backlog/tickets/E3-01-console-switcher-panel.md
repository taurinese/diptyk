---
id: E3-01
epic: E3
epic_title: Console Switcher & Studio Variants
milestone: v0.1.0
priority: P1
size: S
type: feature
status: Todo
depends_on: [E1-02, E2-02]
implements: [FR-007]
issue: null
---

# E3-01 — Minimalist console switcher on Display 4 linked to top studio

## Context
When the user selects the TV/Console zone, Display `4` renders a pure typographic system switcher (installed systems + CRT/OLED tag) that updates `LauncherState.activeConsoleId` and filters the 3D shelf.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/ui/ConsoleSwitcherView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/BottomPresentation.kt`

## Interfaces
- Consumes: `SystemRegistry.allSystems()`, `LauncherState.activeConsoleId`
- Produces: `onSelectConsole(systemId)` updating both top studio render and bottom shelf filter

## Acceptance Criteria
- [ ] Selecting a console updates `LauncherState.activeConsoleId` and persists the last chosen system across restarts — Verify: `./gradlew testDebugUnitTest --tests "*ConsoleSwitcherTest"` → `BUILD SUCCESSFUL`
- [ ] Switching from GameCube to Switch updates Display `0` studio visuals and filters Display `4` shelf immediately — Verify: device: `adb.exe shell screencap -d 0` and `-d 4` confirm synchronized switch

## Not in scope
- Custom console ordering or hiding empty systems (`v0.2.0`).

## Review Focus
- Preserve full `Odin Controller` D-Pad up/down + `A` navigation without requiring touch.

## Log
