---
id: E14-07
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #66
depends_on: []
implements: [FR-006]
---

# E14-07 — Relaunch the last game and persist estimated play sessions

## Files
PlaySessionStore.kt, PlaySessionStoreTest.kt, MainActivity.kt, LaptopZoneView.kt, launcher_strings.xml (en/fr), ResumeAndSessionIntegrationTest.kt

## Interfaces
Relaunch the last known game from the laptop. Count elapsed time only once through process death and discard invalid sessions or sessions spanning reboots.

## Acceptance Criteria
- [x] Relaunch the last known game from the laptop. Count elapsed time only once through process death and discard invalid sessions or sessions spanning reboots. Verify: `./gradlew testDebugUnitTest --tests '*Session*'` → BUILD SUCCESSFUL.

## Not in scope
Emulator savestates, usage tracking, and hardware validation.
