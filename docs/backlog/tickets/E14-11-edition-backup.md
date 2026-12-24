---
id: E14-11
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #108
depends_on: [E14-10, E13-05]
implements: [FR-009]
---

# E14-11 — Preserve regional edition choices in portable backups

## Files
SettingsBackup.kt, EditionPreferenceStore.kt, SettingsBackupTest.kt or related backup tests and backup documentation

## Interfaces
Round-trip regional edition preferences with the local settings backup. Validate allowed keys and values before writes, reject malformed input without changing any stores, preserve existing preferences for older backups lacking this section and support clearing via an explicit empty section. Keep unrelated and private data excluded.

## Acceptance Criteria
- [x] Round-trip regional edition preferences with the local settings backup. Validate allowed keys and values before writes, reject malformed input without changing any stores, preserve existing preferences for older backups lacking this section and support clearing via an explicit empty section. Keep unrelated and private data excluded. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.

## Not in scope
Backing up ROMs or artwork, changing grouping or launching behavior, remote sync.
