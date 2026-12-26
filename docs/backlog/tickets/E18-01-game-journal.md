---
id: E18-01
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P0
size: M
type: feature
status: In Progress
issue: 132
depends_on: [E14-13]
implements: [FR-010]
---

# E18-01 — Keep a private per-game journal in the library

## Files
LibraryBrowser.kt, GameJournal.kt, GameJournalDialog.kt and their tests.

## Interfaces
- Consumes: the selected GameEntry, LibraryMetadataStore and the app language.
- Produces: a bilingual library action to view last launch and estimated playtime, edit a bounded multiline local note, and keep it across launches.

## Acceptance Criteria
- [ ] Open the journal via a game’s library actions with or without regional editions. Show existing statistics or a clear empty state. Save, reopen, cancel and clear without changing other games, including games with identical titles. Verify: `./gradlew testDebugUnitTest --tests '*Journal*' --tests '*LibraryBrowser*'` → BUILD SUCCESSFUL.
- [ ] Bound note size, keep notes private on this device and preserve existing actions. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Live secondary display, cloud sync, portable note export, and physical input verification on Thor.
