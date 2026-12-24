---
id: E14-08
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #69
depends_on: []
implements: [FR-006]
---

# E14-08 — Open microSD games with a read-only content URI

## Files
AndroidManifest.xml, RomProvider.kt, EmulatorLauncher.kt, RomProviderTest.kt, EmulatorLauncherOverrideTest.kt

## Interfaces
Grant read access to a single file in the selected system below an active storage root. Reject writes and stale or redirected grants and preserve emulator path extras.

## Acceptance Criteria
- [x] Grant read access to a single file in the selected system below an active storage root. Reject writes and stale or redirected grants and preserve emulator path extras. Verify: `./gradlew testDebugUnitTest --tests '*RomProvider*'` → BUILD SUCCESSFUL.

## Not in scope
Multi-file grants for emulators with custom companion file lookup.
