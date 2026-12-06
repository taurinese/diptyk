---
id: E10-02
epic: E10
epic_title: 3D Shelf Polish, Console Prompts & Auto Wi-Fi Drop
milestone: v0.3.2
priority: P1
size: S
type: feature
status: Done
depends_on: [E10-01, E7-02]
implements: [FR-003, FR-007]
---

# E10-02 — Console-specific button prompt badges & icon-only refresh button on 3D shelf

## Context
Button prompts on the 3D shelf should visually match the active game's console brand (PlayStation `□`/`△`/`✕`/`○` vs Nintendo/Sega `X`/`Y`/`A`/`B` circular badges), and the shelf should include a discrete icon-only refresh button (`↻`) in the top-right corner so users can rescan ROMs & covers directly without leaving the shelf.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/ui/ButtonGlyphs.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/ui/ButtonGlyphsTest.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/BottomShelfView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/BottomPresentation.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`

## Interfaces
- Consumes: `SystemSpec.brand`, `onRescanLibrary` callback
- Produces: `ButtonGlyphs.forSystem(systemId)` circular button prompts and top-right icon-only rescan trigger

## Acceptance Criteria
- [ ] `ButtonGlyphs.forSystem` returns PlayStation glyphs (`□`, `△`, `✕`, `○`) for Sony systems and `X`/`Y`/`A`/`B` glyphs for Nintendo/Sega systems — Verify: `./gradlew testDebugUnitTest --tests "*ButtonGlyphsTest"` → `BUILD SUCCESSFUL`
- [ ] Tapping the icon-only top-right refresh button on Display `4` triggers a library & cover rescan — Verify: unit test + device check

## Not in scope
- Remappable controller button bindings.

## Review Focus
- Keep the refresh button icon-only (zero text) and visually balanced with the top filter pills.

## Log
