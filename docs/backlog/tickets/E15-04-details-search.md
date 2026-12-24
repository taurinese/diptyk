---
id: E15-04
epic: E15
epic_title: Studio and artwork
milestone: v0.8.0
priority: P0
size: M
type: feature
status: Done
issue: #76
depends_on: []
implements: [FR-005]
---

# E15-04 — Search game details and order the library by release year or genre

## Files
LibraryBrowserIndex.kt, LibraryBrowser.kt, LibraryBrowserTest.kt, GameMetadataStore.kt

## Interfaces
Index local corrections alongside titles and systems. Sort by newest release or normalized genre, missing values last. Search with accent folding and retain the original game identity.

## Acceptance Criteria
- [x] Index local corrections alongside titles and systems. Sort by newest release or normalized genre, missing values last. Search with accent folding and retain the original game identity. Verify: `./gradlew testDebugUnitTest --tests '*LibraryBrowser*'` → BUILD SUCCESSFUL.

## Not in scope
External metadata lookup and online providers.
