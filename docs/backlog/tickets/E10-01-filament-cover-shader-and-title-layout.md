---
id: E10-01
epic: E10
epic_title: 3D Shelf Polish, Console Prompts & Auto Wi-Fi Drop
milestone: v0.3.2
priority: P0
size: S
type: feature
status: Done
depends_on: [E6-02]
implements: [FR-003, FR-005]
---

# E10-01 — Fix Filament CoverArtwork shader binding & center game title under lifted 3D box

## Context
Official boxart PNGs are downloaded to cache but did not display on the 3D cases because `gltfio`'s `CoverArtwork` material kept `baseColorIndex = -1` and dark `baseColorFactor`. Enabling `baseColorIndex = 0` + `baseColorFactor = (1, 1, 1, 1)` lights up all cached covers, while lifting the 3D box slightly makes room for a centered game title directly beneath the boxart above the bottom black bar.

## Files
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/FilamentShelfRenderer.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/BottomShelfView.kt`

## Interfaces
- Consumes: `CoverCache.resolveLocalOnly`, `FallbackCoverGenerator`
- Produces: Textured 3D cases + lifted framing with centered title under boxart and console/emulator bar at bottom

## Acceptance Criteria
- [ ] `FilamentShelfRenderer` binds `baseColorIndex = 0`, `baseColorFactor = 1f`, and `baseColorMap` on `CoverArtwork` so cached covers render crisply on Display `4` — Verify: `./gradlew testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL` + device check on AYN Thor

## Not in scope
- External metadata scraping (description/year/genre).

## Review Focus
- Ensure fallback procedural covers also render cleanly with `baseColorFactor = (1, 1, 1, 1)`.

## Log
