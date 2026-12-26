---
id: E18-04
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P1
size: M
type: feature
status: Todo
issue: 135
depends_on: [E18-03]
implements: [FR-010]
---

# E18-04 — Pan and zoom a local map while playing

## Files
Journal dialog, companion activity, map loader, map view, journal attachment resolver and tests.

## Interfaces
Read a matching user-provided .map.png, .map.jpg or .map.webp sidecar from the ROM folder. Make it available before and during play. Decode sampled images off the main thread with pixel and byte limits.

## Acceptance Criteria
- [ ] Fit the map initially, zoom around a point, pan, clamp and reset. Reject broken or oversized images safely. Confirm a map-only game can open the companion, and closing or switching never displays the previous map. Verify: `./gradlew testDebugUnitTest --tests '*GameMap*' --tests '*Companion*'` → BUILD SUCCESSFUL.
- [ ] Preserve the rest of the app. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Bundled assets, external services, automatic player tracking and emulator memory access.
