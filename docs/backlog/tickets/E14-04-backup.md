---
id: E14-04
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #61
depends_on: []
implements: [FR-009]
---

# E14-04 — Export and restore settings with the Android document picker

## Files
backup/SettingsBackup.kt, backup/BackupDocuments.kt, SettingsBackupTest.kt, LaunchOverrideStore.kt, MainActivity.kt, LaptopZoneView.kt

## Interfaces
Validate the complete JSON before restoring filters, favorites, progress, collections, playtime and selected emulators. Never include ROMs, BIOS or credentials.

## Acceptance Criteria
- [x] Validate the complete JSON before restoring filters, favorites, progress, collections, playtime and selected emulators. Never include ROMs, BIOS or credentials. Verify: `./gradlew testDebugUnitTest --tests '*SettingsBackup*'` → BUILD SUCCESSFUL.

## Not in scope
Transferring local media files and storage permissions.
