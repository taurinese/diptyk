---
id: E15-03
epic: E15
epic_title: Studio and artwork
milestone: v0.8.0
priority: P0
size: M
type: feature
status: Done
issue: #74
depends_on: []
implements: [FR-005]
---

# E15-03 — Restore language and portable game details while keeping device media private

## Files
SettingsBackup.kt, SettingsBackupTest.kt

## Interfaces
Preserve title, year, description, genre, studio, publisher, player count, region and language. Reject invalid years and locales before writes. Keep local artwork paths off the wire.

## Acceptance Criteria
- [x] Preserve title, year, description, genre, studio, publisher, player count, region and language. Reject invalid years and locales before writes. Keep local artwork paths off the wire. Verify: `./gradlew testDebugUnitTest --tests '*SettingsBackup*'` → BUILD SUCCESSFUL.

## Not in scope
Transferring cover images or screenshot files.
