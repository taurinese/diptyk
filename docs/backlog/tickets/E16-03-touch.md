---
id: E16-03
epic: E16
epic_title: Polish and accessibility
milestone: v0.9.0
priority: P0
size: M
type: feature
status: Done
issue: #86
depends_on: []
implements: [FR-003]
---

# E16-03 — Make shelf prompts and carousel taps actionable for touch and accessibility

## Files
BottomShelfView.kt, ConsoleSwitcherView.kt, ShelfTouchTest.kt

## Interfaces
Expose named, clickable play, favorite and inspection actions. Route accessible clicks through the same handlers as taps and never launch a game on a cancelled gesture.

## Acceptance Criteria
- [x] Expose named, clickable play, favorite and inspection actions. Route accessible clicks through the same handlers as taps and never launch a game on a cancelled gesture. Verify: `./gradlew testDebugUnitTest --tests '*ShelfTouch*'` → BUILD SUCCESSFUL.

## Not in scope
Physical controller configuration and new graphics.
