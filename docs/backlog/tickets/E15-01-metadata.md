---
id: E15-01
epic: E15
epic_title: Studio and artwork
milestone: v0.8.0
priority: P0
size: M
type: feature
status: Done
issue: #71
depends_on: []
implements: [FR-005]
---

# E15-01 — Edit game details offline in the global library

## Files
GameMetadata.kt, GameMetadataStore.kt, GameMetadataEditorDialog.kt, GameMetadataStoreTest.kt, GameMetadataEditorDialogTest.kt, LibraryBrowser.kt, LibraryBrowserTest.kt, MainActivity.kt

## Interfaces
Edit optional game details from the browser using touch or controller. Retain the original file and ID and apply a saved display title after reopening.

## Acceptance Criteria
- [x] Edit optional game details from the browser using touch or controller. Retain the original file and ID and apply a saved display title after reopening. Verify: `./gradlew testDebugUnitTest --tests '*GameMetadata*'` → BUILD SUCCESSFUL.

## Not in scope
Rendering screenshots and cover overrides, search facets and media backups.
