---
id: E12-02
epic: E12
epic_title: Scalable shelf and index
milestone: v0.5.0
priority: P0
size: M
type: feature
status: Done
issue: #56
depends_on: []
implements: [FR-005]
---

# E12-02 — Show cached games before refreshing storage

## Files
LibraryIndex.kt, LibraryIndexDatabase.kt, LibraryIndexTest.kt, app/build.gradle.kts, Room schemas v1 and v2, MainActivity.kt

## Interfaces
Load only the current roots from Room, apply transactional deltas, migrate file stats and preserve previous IDs on collision.

## Acceptance Criteria
- [x] Load only the current roots from Room, apply transactional deltas, migrate file stats and preserve previous IDs on collision. Verify: `./gradlew testDebugUnitTest --tests '*LibraryIndex*'` → BUILD SUCCESSFUL.

## Not in scope
Skipping directory walks when a volume changes externally.
