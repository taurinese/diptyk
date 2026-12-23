---
id: E11-03
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #51
depends_on: []
implements: [FR-005]
---

# E11-03 — Discover games and diagnose storage across internal and removable volumes

## Files
RomScanner.kt, StorageRoots.kt, MainActivity.kt, LaptopZoneView.kt, RomScannerTest.kt, StorageRootsTest.kt, file_paths.xml

## Interfaces
Configurable roots scan recursively, overlapping directories do not duplicate games, and missing access leads to a recovery action.

## Acceptance Criteria
- [x] Configurable roots scan recursively, overlapping directories do not duplicate games, and missing access leads to a recovery action. Verify: `./gradlew testDebugUnitTest --tests '*StorageRootsTest*'` → BUILD SUCCESSFUL.

## Not in scope
Incremental Room index and physical microSD ejection tests.
