---
id: E13-04
epic: E13
epic_title: Library navigation
milestone: v0.6.0
priority: P0
size: M
type: feature
status: Done
issue: #87
depends_on: []
implements: [FR-003]
---

# E13-04 — Navigate larger shelves and rotate cases with the Odin sticks

## Files
ShelfInput.kt, MainActivity.kt, ShelfInputTest.kt

## Interfaces
Accelerate held navigation on large libraries. Handle left-stick movement, dead zones, repeat cancellation and inspection rotation without changing games. Reset on pause, lost focus or zone change.

## Acceptance Criteria
- [x] Accelerate held navigation on large libraries. Handle left-stick movement, dead zones, repeat cancellation and inspection rotation without changing games. Reset on pause, lost focus or zone change. Verify: `./gradlew testDebugUnitTest --tests '*ShelfInput*'` → BUILD SUCCESSFUL.

## Not in scope
Hardware tuning and per-user axis remapping.
