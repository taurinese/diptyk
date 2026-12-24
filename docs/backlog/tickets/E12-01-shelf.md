---
id: E12-01
epic: E12
epic_title: Scalable shelf and index
milestone: v0.5.0
priority: P0
size: M
type: feature
status: Done
issue: #53
depends_on: []
implements: [FR-003]
---

# E12-01 — Bound Filament shelf work to the visible window

## Files
FilamentShelfRenderer.kt, ShelfWindow.kt, ShelfCoverLoader.kt, ShelfWindowTest.kt

## Interfaces
Traversing 10,000 games uses nine slots, refreshes the selected case, cancels stale decodes and suppresses idle frames.

## Acceptance Criteria
- [x] Traversing 10,000 games uses nine slots, refreshes the selected case, cancels stale decodes and suppresses idle frames. Verify: `./gradlew testDebugUnitTest --tests '*ShelfWindow*'` → BUILD SUCCESSFUL.

## Not in scope
Native GPU measurements on Thor.
