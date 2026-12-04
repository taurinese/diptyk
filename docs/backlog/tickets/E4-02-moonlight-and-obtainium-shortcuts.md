---
id: E4-02
epic: E4
epic_title: Laptop Zone (Wi-Fi Drop & Tools)
milestone: v0.1.0
priority: P2
size: S
type: feature
status: Todo
depends_on: [E4-01]
implements: [FR-009]
issue: null
---

# E4-02 — 1-tap Moonlight & Obtainium launchers in Laptop zone

## Context
Adds clean monochrome actions inside the Laptop zone on Display `4` to launch Moonlight (`com.limelight`) for PC streaming and Obtainium (`dev.imranr.obtainium`) for emulator updates, plus a manual library rescan trigger.

## Files
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/LaptopZoneView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/launch/EmulatorLauncher.kt`

## Interfaces
- Consumes: Android `PackageManager.getLaunchIntentForPackage`
- Produces: `launchApp(packageName)` with graceful fallback toast if an app is not installed

## Acceptance Criteria
- [ ] Moonlight and Obtainium buttons resolve launch intents cleanly and fail gracefully if uninstalled — Verify: `./gradlew testDebugUnitTest --tests "*ToolLaunchTest"` → `BUILD SUCCESSFUL`
- [ ] Tapping Moonlight or Obtainium on AYN Thor opens each app directly — Verify: device: `adb.exe shell dumpsys activity activities | grep topResumedActivity` confirms target app opens

## Not in scope
- Direct Moonlight Sunshine pairing UI inside `dip/tyk`.

## Review Focus
- Never hardcode activity class names when `getLaunchIntentForPackage` suffices.

## Log
