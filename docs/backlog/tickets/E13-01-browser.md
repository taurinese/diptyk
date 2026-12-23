---
id: E13-01
epic: E13
epic_title: Library navigation
milestone: v0.6.0
priority: P0
size: M
type: feature
status: Done
issue: #54
depends_on: []
implements: [FR-003]
---

# E13-01 — Browse and organize games across consoles

## Files
LibraryBrowser.kt, LibraryBrowserIndex.kt, GameProgressStore.kt, LibraryBrowserTest.kt, MainActivity.kt, BottomShelfView.kt, DualDisplayLifecycleTest.kt

## Interfaces
Global search, collections, progress and cross-console filters open by touch or Start. Choosing a game selects its console and case.

## Acceptance Criteria
- [x] Global search, collections, progress and cross-console filters open by touch or Start. Choosing a game selects its console and case. Verify: `./gradlew testDebugUnitTest --tests '*LibraryBrowser*'` → BUILD SUCCESSFUL.

## Not in scope
Year and genre sorting without metadata.
