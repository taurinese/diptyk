---
id: E2-03
epic: E2
epic_title: Single-Row 3D Shelf & Library
milestone: v0.1.0
priority: P0
size: M
type: feature
status: Todo
depends_on: [E2-02]
implements: [FR-006]
issue: null
---

# E2-03 — Launch ROMs directly in the 11 installed emulators

## Context
Pressing `A` or tapping Play on the centered 3D game box launches the exact configured Android emulator on the AYN Thor via explicit Android `Intent` with the ROM URI/path.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/launch/EmulatorLauncher.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/launch/EmulatorLauncherTest.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`

## Interfaces
- Consumes: `GameEntry` (`systemId`, `romFile`), `SystemRegistry` package/activity mappings
- Produces: `EmulatorLauncher.buildIntent(game): Intent`, `EmulatorLauncher.launch(context, game): Result<Unit>`

## Acceptance Criteria
- [ ] Explicit intents generated cleanly for Dolphin, ARMSX2, DuckStation, PPSSPP, Flycast, Azahar, MelonDS, Eden, Vita3K, and RetroArch — Verify: `./gradlew testDebugUnitTest --tests "*EmulatorLauncherTest"` → `BUILD SUCCESSFUL`
- [ ] Launching a real test ROM on AYN Thor opens the target emulator directly and returns cleanly to `dip/tyk` on exit — Verify: device: `adb.exe shell dumpsys activity activities | grep topResumedActivity` confirms emulator activity active

## Not in scope
- Per-game custom emulator overrides (`v0.2.0`).

## Review Focus
- Handle `FileProvider` `content://` URIs vs raw file paths for Android 13 emulators that reject `file://` URIs.

## Log
