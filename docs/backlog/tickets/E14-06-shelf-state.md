---
id: E14-06
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #65
depends_on: []
implements: [FR-003]
---

# E14-06 — Restore the selected game and filter for each console

## Files
ShelfStateStore.kt, ShelfStateStoreTest.kt, BottomShelfView.kt, BottomShelfSelectionTest.kt, MainActivity.kt, ResumeAndSessionIntegrationTest.kt, SettingsBackup.kt, SettingsBackupTest.kt

## Interfaces
Preserve the selected ID through reordering, console changes, empty initial lists and activity restarts. Include per-system filter and selection in backups.

## Acceptance Criteria
- [x] Preserve the selected ID through reordering, console changes, empty initial lists and activity restarts. Include per-system filter and selection in backups. Verify: `./gradlew testDebugUnitTest --tests '*Shelf*'` → BUILD SUCCESSFUL.

## Not in scope
Emulator session duration and relaunch.
