---
id: E11-09
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #99
depends_on: []
implements: [FR-008]
---

# E11-09 — Resume interrupted large file uploads in the paired browser session

## Files
ResumableImports.kt, WifiDropServer.kt, ImportFile.kt, ResumableImportTest.kt, tools/wifidrop/resume.test.cjs, README.md, docs/ROADMAP.md

## Interfaces
Offer resume for large individual game files within one paired session. Keep the existing file intact until a complete payload arrives. Check the confirmed offset and target, reject stale writes, avoid duplicate publication or batch events, and clean staging files on cancellation or session stop.

## Acceptance Criteria
- [x] Offer resume for large individual game files within one paired session. Keep the existing file intact until a complete payload arrives. Check the confirmed offset and target, reject stale writes, avoid duplicate publication or batch events, and clean staging files on cancellation or session stop. Verify: `./gradlew testDebugUnitTest --tests '*ResumableImport*'` → BUILD SUCCESSFUL.

- [x] Resume after a lost response and cancel from the browser. Verify: `node --test tools/wifidrop/resume.test.cjs` → 2 passed.

## Not in scope
Cross-session resume, partial archive extraction, images and removable volume writes.
