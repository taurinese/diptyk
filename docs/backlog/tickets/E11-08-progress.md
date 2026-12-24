---
id: E11-08
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #97
depends_on: []
implements: [FR-008]
---

# E11-08 — Show live Wi-Fi Drop progress on the laptop

## Files
WifiDropServer.kt, ImportFile.kt, MainActivity.kt, LaptopZoneView.kt, TransferProgressTest.kt, values/launcher_strings.xml, values-fr/launcher_strings.xml

## Interfaces
Report the current file and percentage before completion, retain independent progress across concurrent connections, and hide progress after cancellation, server stop or completed upload. Preserve the final batch status and never count a partial upload as successful.

## Acceptance Criteria
- [x] Report the current file and percentage before completion, retain independent progress across concurrent connections, and hide progress after cancellation, server stop or completed upload. Preserve the final batch status and never count a partial upload as successful. Verify: `./gradlew testDebugUnitTest --tests '*TransferProgress*'` → BUILD SUCCESSFUL.

## Not in scope
Byte-level resume and archive entry progress.
