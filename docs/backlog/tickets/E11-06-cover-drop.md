---
id: E11-06
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #93
depends_on: []
implements: [FR-008]
---

# E11-06 — Receive local game covers through the paired Wi-Fi Drop session

## Files
WifiDropServer.kt, ImportFile.kt, CoverImport.kt, MainActivity.kt, CoverImportTest.kt, README.md, docs/ROADMAP.md

## Interfaces
Accept bounded PNG, JPEG or WebP covers for a matching game in internal storage. Validate the image before publication, require a choice on ambiguous matches, preserve duplicates and refresh the shelf after a batch.

## Acceptance Criteria
- [x] Accept bounded PNG, JPEG or WebP covers for a matching game in internal storage. Validate the image before publication, require a choice on ambiguous matches, preserve duplicates and refresh the shelf after a batch. Verify: `./gradlew testDebugUnitTest --tests '*CoverImport*'` → BUILD SUCCESSFUL.

## Not in scope
Archive artwork, remote metadata and writing to removable media.
