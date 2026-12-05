---
id: E7-02
epic: E7
epic_title: Favorites, Recents & Playtime
milestone: v0.3.0
priority: P1
size: S
type: feature
status: Todo
depends_on: [E7-01, E2-02]
implements: [FR-003, FR-005]
---

# E7-02 — Shelf filter tabs (All / Favorites / Recents), favorite toggle & playtime HUD

## Context
Adds whisper-quiet filter pills (`TOUS` · `FAVORIS` · `RÉCENTS`) on the 3D shelf (switchable via `L2`/`R2` or tap), lets the user toggle favorite on the centered game with `X`, tracks session playtime automatically when returning from an emulator, and shows playtime discretely in the bottom metadata line.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/ui/ShelfFilter.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/BottomShelfView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/BottomPresentation.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/ui/ShelfFilterTest.kt`

## Interfaces
- Consumes: `LibraryMetadataStore`, `Odin Controller` (`BUTTON_X`, `BUTTON_L2`, `BUTTON_R2`)
- Produces: Filtered & sorted game list (`ALL`, `FAVORITES`, `RECENTS`) and automatic playtime tracking on emulator exit

## Acceptance Criteria
- [ ] `ShelfFilter` accurately filters `FAVORITES` and sorts `RECENTS` by most recent launch timestamp — Verify: `./gradlew testDebugUnitTest --tests "*ShelfFilterTest"` → `BUILD SUCCESSFUL`
- [ ] Pressing `X` toggles favorite on the selected game and returning from an emulator updates playtime automatically — Verify: unit test + device verification

## Not in scope
- Custom user collections / folders.

## Review Focus
- Keep the filter bar whisper-quiet so it preserves the dark minimalist aesthetic of Display `4`.

## Log
