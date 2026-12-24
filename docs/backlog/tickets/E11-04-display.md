---
id: E11-04
epic: E11
epic_title: Reliable library and transfers
milestone: v0.4.0
priority: P0
size: M
type: feature
status: Done
issue: #52
depends_on: []
implements: [FR-001]
---

# E11-04 — Swap studio and interaction roles on the actual displays

## Files
display/{MainActivity,BottomPresentation,DisplaySwapPlanner,InteractionSurfaceHost}.kt and corresponding tests

## Interfaces
In Robolectric the swap action changes which display hosts each real view, preserves input routing and handles reconnection without duplicate interactive hosts.

## Acceptance Criteria
- [x] In Robolectric the swap action changes which display hosts each real view, preserves input routing and handles reconnection without duplicate interactive hosts. Verify: `./gradlew testDebugUnitTest --tests '*display*'` → BUILD SUCCESSFUL.

## Not in scope
Physical Thor GPU and touch calibration.
