---
id: E14-02
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #59
depends_on: []
implements: [FR-007]
---

# E14-02 — Add Master System, Neo Geo, PC Engine and Arcade to the shelf

## Files
library/SystemRegistry, console and case assets, launch profiles, UI mapping, corresponding tests and generation script

## Interfaces
All 22 systems are reachable with mapped cases and RetroArch defaults, including neutral assets for additional platforms.

## Acceptance Criteria
- [x] All 22 systems are reachable with mapped cases and RetroArch defaults, including neutral assets for additional platforms. Verify: `./gradlew testDebugUnitTest --tests '*RetroSystems*'` → BUILD SUCCESSFUL.

## Not in scope
Dedicated Cycles scenes for the four new systems and emulator verification on Thor.
