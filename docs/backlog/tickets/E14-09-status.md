---
id: E14-09
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #78
depends_on: []
implements: [FR-009]
---

# E14-09 — Show system status in the laptop on demand

## Files
LaptopZoneView.kt, ThorStatusStrip.kt, thor_status.xml (en/fr), BatteryStatusTest.kt, LaptopStatusTest.kt

## Interfaces
Show time, battery level, charge state, Wi-Fi and free space in the laptop. Stop listening while hidden or detached.

## Acceptance Criteria
- [x] Show time, battery level, charge state, Wi-Fi and free space in the laptop. Stop listening while hidden or detached. Verify: `./gradlew testDebugUnitTest --tests '*Status*'` → BUILD SUCCESSFUL.

## Not in scope
Always-on overlay and hardware measurements.
