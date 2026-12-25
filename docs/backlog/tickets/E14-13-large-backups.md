---
id: E14-13
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #117
depends_on: [E14-12]
implements: [FR-009]
---

# E14-13 — Round-trip large 10,000-game backups with bounded resource use

## Files
SettingsBackup.kt, BackupDocuments.kt, BackupJson.kt, backup scale and boundary tests, docs/ARCHITECTURE.md

## Interfaces
Preserve version 1 compatibility and validate before opening the destination or writing preferences. Round-trip 10,000 portable games in separate profiles with (a) favorites, last-played times and durations and (b) title, description, genre and year. Compare restored values. Bound UTF-8 bytes, aggregate entries and set members during parsing. Keep existing per-set, per-field, depth, duplicate-key and type checks. Avoid allocating the full maximum for small documents. Reject oversized streams without modifying preferences.

## Acceptance Criteria
- [x] Preserve version 1 compatibility and validate before opening the destination or writing preferences. Round-trip 10,000 portable games in separate profiles with (a) favorites, last-played times and durations and (b) title, description, genre and year. Compare restored values. Bound UTF-8 bytes, aggregate entries and set members during parsing. Keep existing per-set, per-field, depth, duplicate-key and type checks. Avoid allocating the full maximum for small documents. Reject oversized streams without modifying preferences. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.

## Not in scope
Unbounded imports, a schema change, media or ROM payloads, and claims about Thor memory or latency without hardware measurements.
