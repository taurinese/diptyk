---
id: E15-05
epic: E15
epic_title: Studio and artwork
milestone: v0.8.0
priority: P0
size: M
type: feature
status: Done
issue: #83
depends_on: []
implements: [FR-005]
---

# E15-05 — Bound cover downloads and stop background requests on cancellation

## Files
CoverFetcher.kt, CoverCache.kt, CoverFetcherTest.kt

## Interfaces
Bound individual responses, handle failed cache writes and cancelled downloads, and stop scheduling further titles or callbacks when the activity stops.

## Acceptance Criteria
- [x] Bound individual responses, handle failed cache writes and cancelled downloads, and stop scheduling further titles or callbacks when the activity stops. Verify: `./gradlew testDebugUnitTest --tests '*CoverFetcher*'` → BUILD SUCCESSFUL.

## Not in scope
Cancelling an already blocked HTTP read before its timeout.
