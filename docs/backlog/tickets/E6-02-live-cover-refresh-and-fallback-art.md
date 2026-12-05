---
id: E6-02
epic: E6
epic_title: Smart Boxart & Live Cover Pipeline
milestone: v0.3.0
priority: P1
size: S
type: feature
status: Done
depends_on: [E6-01, E2-02]
implements: [FR-003, FR-005]
---

# E6-02 — Live Filament cover texture refresh & minimalist procedural fallback art

## Context
When an official cover finishes downloading in the background, the 3D box on Display `4` should update its texture live without restarting the launcher. When no cover is available (offline or homebrew ROM), a clean minimalist cover bitmap (game title + console accent color) should be generated so no 3D case looks blank.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/ui/FallbackCoverGenerator.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/FilamentShelfRenderer.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/BottomShelfView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/ui/FallbackCoverGeneratorTest.kt`

## Interfaces
- Consumes: `GameEntry`, `CoverCache`, `CoverFetcher`
- Produces: `FallbackCoverGenerator.generate(game): Bitmap`, `FilamentShelfRenderer.refreshCover(game)`

## Acceptance Criteria
- [ ] Procedural fallback generator produces a clean non-empty bitmap with the game title and system accent color — Verify: `./gradlew testDebugUnitTest --tests "*FallbackCoverGeneratorTest"` → `BUILD SUCCESSFUL`
- [ ] Newly downloaded covers trigger a live texture refresh on the 3D shelf without rebuilding the Filament engine — Verify: unit test + device verification

## Not in scope
- Custom back-cover art editing.

## Review Focus
- Recycle temporary Android `Bitmap` instances cleanly after uploading to Filament textures to avoid native memory leaks.

## Log
