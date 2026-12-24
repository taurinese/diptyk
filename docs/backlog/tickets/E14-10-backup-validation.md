---
id: E14-10
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #91
depends_on: []
implements: [FR-009]
---

# E14-10 — Reject ambiguous and deeply nested backup documents before restore

## Files
SettingsBackup.kt, BackupJson.kt, SettingsBackupTest.kt

## Interfaces
Reject duplicate object members, unexpected nesting and invalid documents with no changes to local settings. Preserve escaped characters and large integer timestamps in valid exports.

## Acceptance Criteria
- [x] Reject duplicate object members, unexpected nesting and invalid documents with no changes to local settings. Preserve escaped characters and large integer timestamps in valid exports. Verify: `./gradlew testDebugUnitTest --tests '*SettingsBackup*'` → BUILD SUCCESSFUL.

## Not in scope
Cross-store disk failure recovery and embedded artwork.
