---
id: E14-01
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #57
depends_on: []
implements: [FR-009]
---

# E14-01 — Open installed games and apps from the laptop

## Files
AndroidManifest.xml, AndroidAppsDialog.kt, AndroidAppsQuery.kt, MainActivity.kt, LaptopZoneView.kt, AndroidAppsDialogTest.kt, AndroidAppsFilterTest.kt, AndroidAppsQueryTest.kt

## Interfaces
Only launcher activities appear. The app drawer excludes dip/tyk, finds Wuthering Waves and handles Android game categories and controller dismissal.

## Acceptance Criteria
- [x] Only launcher activities appear. The app drawer excludes dip/tyk, finds Wuthering Waves and handles Android game categories and controller dismissal. Verify: `./gradlew testDebugUnitTest --tests '*AndroidApps*'` → BUILD SUCCESSFUL.

## Not in scope
Verifying third-party gameplay on the Thor.
