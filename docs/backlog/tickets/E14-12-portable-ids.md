---
id: E14-12
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #111
depends_on: [E14-11]
implements: [FR-009]
---

# E14-12 — Keep device-specific duplicate paths out of portable backups

## Files
SettingsBackup.kt, BackupDocuments.kt, portable game ID handling, English and French launcher strings, backup tests and backup documentation.

## Interfaces
The scanner and index may disambiguate duplicate games using a system ID followed by :@/ and an absolute path, sometimes with a numeric suffix. Keep these device-local paths out of portable game references. Continue to accept legacy version 1 documents, validate them fully before writes and visibly report omitted references. Preserve local-only associations during restore. Never infer a match by title.

## Acceptance Criteria
- [x] Export portable references only across favorites, collections, history, status, playtime, game details, emulator choices, shelf selection and edition preferences. Cover mixed sets, disambiguation suffixes, ordinary relative IDs and paths embedded in keys. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.
- [x] A legacy version 1 backup with device-local references still restores its portable data. Do not introduce unresolved absolute IDs or erase existing local-only data, including members of mixed collections. Reject malformed content before any writes. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.
- [x] Show the number of skipped device-specific games after export or restore in English and French, without printing paths. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.

## Not in scope
Changes to game identity in the scanner or index, guessing duplicate matches, replacing user files, artwork payloads, and manual reassociation.
