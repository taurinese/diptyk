---
id: E11-05
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #67
depends_on: []
implements: [FR-008]
---

# E11-05 — Import folders, track sets and ZIP batches with explicit target checks

## Files
RomExtensionRouter.kt, WifiDropServer.kt, ZipRomExtractor.kt, MainActivity.kt, RomExtensionRouterTest.kt, ImportTest.kt, ZipRomExtractorTest.kt

## Interfaces
Validate chosen targets, keep explicit arcade archives intact, report skipped entries, and refresh after a completed batch. Support folder selection, ETA and cancellation.

## Acceptance Criteria
- [x] Validate chosen targets, keep explicit arcade archives intact, report skipped entries, and refresh after a completed batch. Support folder selection, ETA and cancellation. Verify: `./gradlew testDebugUnitTest --tests '*wifidrop*'` → BUILD SUCCESSFUL.

## Not in scope
Resuming partial bytes, 7z and cover import.
