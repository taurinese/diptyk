---
id: E11-07
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #96
depends_on: []
implements: [FR-008]
---

# E11-07 — Review and clear recent Wi-Fi Drop imports from the laptop

## Files
TransferHistory.kt, LaptopZoneView.kt, MainActivity.kt, values/launcher_strings.xml, values-fr/launcher_strings.xml, TransferHistoryTest.kt, docs/ROADMAP.md

## Interfaces
Persist only the last 30 received filenames with time and console or BIOS target. Display newest first from the laptop, exclude local history from backups, and clear after confirmation without deleting imported files.

## Acceptance Criteria
- [x] Persist only the last 30 received filenames with time and console or BIOS target. Display newest first from the laptop, exclude local history from backups, and clear after confirmation without deleting imported files. Verify: `./gradlew testDebugUnitTest --tests '*TransferHistory*'` → BUILD SUCCESSFUL.

## Not in scope
Network access to history, recording rejected data and resuming partial uploads.
