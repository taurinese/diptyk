---
id: E11-02
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #50
depends_on: []
implements: [FR-008]
---

# E11-02 — Start Wi-Fi Drop explicitly with a temporary code and QR

## Files
WifiDropServer.kt, MainActivity.kt, LaptopZoneView.kt, app/build.gradle.kts and Wi-Fi Drop tests

## Interfaces
Starting creates a session, POST requires its code and stopping invalidates it. The page never embeds the code.

## Acceptance Criteria
- [x] Starting creates a session, POST requires its code and stopping invalidates it. The page never embeds the code. Verify: `./gradlew testDebugUnitTest --tests '*wifidrop*'` → BUILD SUCCESSFUL.

## Not in scope
TLS, transfer resumption, scanning and device camera validation.
