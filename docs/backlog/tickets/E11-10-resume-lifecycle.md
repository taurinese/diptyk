---
id: E11-10
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #103
depends_on: [E11-09]
implements: [FR-008]
---

# E11-10 — Resolve abandoned, busy and already completed Wi-Fi transfers

## Files
ResumableImports.kt, WifiDropServer.kt, ResumableImportTest.kt, tools/wifidrop/resume.test.cjs and related staging helpers

## Interfaces
Expire inactive abandoned uploads without losing an active transfer. Distinguish cancellation, publication, busy and unknown requests. Show accurate outcomes in the browser, preserve completed files and avoid duplicate notifications.

## Acceptance Criteria
- [x] Expire inactive abandoned uploads without losing an active transfer. Distinguish cancellation, publication, busy and unknown requests. Show accurate outcomes in the browser, preserve completed files and avoid duplicate notifications. Verify: `./gradlew testDebugUnitTest --tests '*ResumableImport*'` → BUILD SUCCESSFUL.

- [x] Browser displays the verified cancellation result and offers retry for a busy request. Verify: `node --test tools/wifidrop/resume.test.cjs` → all tests pass.

## Not in scope
Cross-session resume or deletion of unverified and unrelated files.
