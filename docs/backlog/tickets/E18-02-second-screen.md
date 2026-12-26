---
id: E18-02
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P0
size: M
type: feature
status: Todo
issue: 133
depends_on: [E18-01]
implements: [FR-010]
---

# E18-02 — Show a journal on the Thor during supported games

## Files
GameJournalDialog.kt, MainActivity.kt, GameCompanionActivity.kt, CompanionSession.kt, AndroidManifest.xml and companion tests.

## Interfaces
Per-game opt-in off by default. Launch a private non-focusable scrollable journal on built-in display 4 for eligible ROMs. Keep controller focus on the game on display 0. No note content in Intents or logs.

## Acceptance Criteria
- [ ] Test opt-in, blank notes, DS and 3DS exclusions, isolation from other screens, launch order, failure recovery, and closing on display loss or launcher return. Verify that delayed activity creation cannot resurrect a cancelled session. Verify: `./gradlew testDebugUnitTest --tests '*Companion*' --tests '*Journal*'` → BUILD SUCCESSFUL.
- [ ] Preserve the rest of the app. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Other display IDs, overlays, physical focus or frame rate claims.
