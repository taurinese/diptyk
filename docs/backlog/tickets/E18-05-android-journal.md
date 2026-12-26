---
id: E18-05
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P1
size: M
type: feature
status: Todo
issue: 136
depends_on: [E18-02]
implements: [FR-010]
---

# E18-05 — Open the journal for installed Android games

## Files
AndroidAppsDialog.kt, GameJournalDialog.kt, CompanionSession.kt, MainActivity.kt and tests.

## Interfaces
From the Android drawer use a long press or a free controller action to open a package-specific journal. Launch installed apps normally, with the same per-game opt-in on a compatible single-display game.

## Acceptance Criteria
- [ ] Isolate IDs by package. Verify the journal, launch, cancellation, missing packages and return with the existing drawer controls intact. Verify: `./gradlew testDebugUnitTest --tests '*AndroidApps*' --tests '*Companion*' --tests '*Journal*'` → BUILD SUCCESSFUL.
- [ ] Preserve the rest of the app. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Reading app-private files, inspecting running apps and automatic detection of dual-screen usage.
