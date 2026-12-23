---
id: E11-01
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #48
depends_on: []
implements: [FR-008]
---

# E11-01 — Preserve existing games through duplicates and incomplete uploads

## Files
wifidrop/{WifiDropServer,ZipRomExtractor,ImportFile}.kt and tests, app/build.gradle.kts

## Interfaces
Multipart and ZIP transfers preserve existing bytes on truncation or duplicate and report the conflict. Keep-both and explicit replacement are available for single files.

## Acceptance Criteria
- [x] Multipart and ZIP transfers preserve existing bytes on truncation or duplicate and report the conflict. Keep-both and explicit replacement are available for single files. Verify: `./gradlew testDebugUnitTest --tests '*wifidrop*'` → BUILD SUCCESSFUL.

## Not in scope
Pairing, routing and resuming partial uploads.
