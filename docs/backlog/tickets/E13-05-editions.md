---
id: E13-05
epic: E13
epic_title: Library navigation
milestone: v0.6.0
priority: P0
size: M
type: feature
status: Done
issue: #102
depends_on: []
implements: [FR-003]
---

# E13-05 — Choose a preferred regional edition from the library

## Files
LibraryBrowser.kt, regional edition matching and preference storage, LibraryBrowser and edition tests

## Interfaces
Offer related editions from the compact browser with X or long press, D-pad and touch, in French and English. Restrict matches to explicit region markers on otherwise equivalent names within one system. Preserve separate game IDs, favorites, progress, discs and revisions. Persist the preferred choice and handle a missing or ambiguous edition without hiding any game.

## Acceptance Criteria
- [x] Offer related editions from the compact browser with X or long press, D-pad and touch, in French and English. Restrict matches to explicit region markers on otherwise equivalent names within one system. Preserve separate game IDs, favorites, progress, discs and revisions. Persist the preferred choice and handle a missing or ambiguous edition without hiding any game. Verify: `./gradlew testDebugUnitTest --tests '*Edition*'` → BUILD SUCCESSFUL.

## Not in scope
Automatic regional inference, shelf layout, scanner changes, deletion, exporting the new preference.
