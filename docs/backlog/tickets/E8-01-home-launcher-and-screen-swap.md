---
id: E8-01
epic: E8
epic_title: Home Launcher, Screen Swap & Auto-Update
milestone: v0.3.0
priority: P1
size: S
type: feature
status: Done
depends_on: [E4-02]
implements: [FR-001, FR-009]
---

# E8-01 — Default Home launcher support (CATEGORY_HOME) & Top/Bottom screen swap setting

## Context
Allows `dip/tyk` to be chosen as the default Android Home launcher on the AYN Thor (`CATEGORY_HOME` + `CATEGORY_DEFAULT`), adds a minimalist Settings section in the Laptop zone with a shortcut to Android's Default Home App picker, and adds a persistent Top ↔ Bottom screen-swap preference.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/state/LauncherSettings.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/LaptopZoneView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/state/LauncherSettingsTest.kt`

## Interfaces
- Consumes: `SharedPreferences`, Android `Settings.ACTION_HOME_SETTINGS`
- Produces: `LauncherSettings.swapScreens` persistence and Home launcher intent filter

## Acceptance Criteria
- [ ] `AndroidManifest.xml` declares `CATEGORY_HOME` & `CATEGORY_DEFAULT`, and `LauncherSettings` persists `swapScreens` cleanly across restarts — Verify: `./gradlew testDebugUnitTest --tests "*LauncherSettingsTest"` → `BUILD SUCCESSFUL`
- [ ] Laptop zone exposes clean monochrome actions to open Default Home settings and toggle screen swap — Verify: `./gradlew testDebugUnitTest --tests "*ToolLaunchTest"` → `BUILD SUCCESSFUL`

## Not in scope
- Multi-user profiles.

## Review Focus
- Handle back-button presses safely when running as `CATEGORY_HOME` so the launcher never exits to a blank screen.

## Log
