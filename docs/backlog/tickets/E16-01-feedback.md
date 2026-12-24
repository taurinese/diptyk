---
id: E16-01
epic: E16
epic_title: Polish and accessibility
milestone: v0.9.0
priority: P0
size: M
type: feature
status: Done
issue: #80
depends_on: []
implements: [FR-003]
---

# E16-01 — Offer separate sound and haptic controls for shelf navigation

## Files
ShelfFeedback.kt, ShelfFeedbackTest.kt, MainActivity.kt, LaptopZoneView.kt, launcher_strings.xml (en/fr), shelf_click.wav, SettingsBackup.kt

## Interfaces
Keep audio and vibration independently optional, persist both preferences, and throttle feedback on quick shelf navigation. Respect device haptic settings.

## Acceptance Criteria
- [x] Keep audio and vibration independently optional, persist both preferences, and throttle feedback on quick shelf navigation. Respect device haptic settings. Verify: `./gradlew testDebugUnitTest --tests '*ShelfFeedback*'` → BUILD SUCCESSFUL.

## Not in scope
Music, spoken guidance and physical speaker calibration.
