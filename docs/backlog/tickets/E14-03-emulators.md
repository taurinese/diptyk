---
id: E14-03
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #60
depends_on: []
implements: [FR-006]
---

# E14-03 — Choose an emulator per platform or game

## Files
launch/ package and launch tests, MainActivity.kt, LaptopZoneView.kt, AndroidManifest.xml

## Interfaces
Use a per-game, per-system or default handler in priority order, reject invalid overrides and support clearing them.

## Acceptance Criteria
- [x] Use a per-game, per-system or default handler in priority order, reject invalid overrides and support clearing them. Verify: `./gradlew testDebugUnitTest --tests '*launch*'` → BUILD SUCCESSFUL.

## Not in scope
Probing private core directories and third-party setup.
