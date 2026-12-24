---
id: E13-03
epic: E13
epic_title: Library navigation
milestone: v0.6.0
priority: P0
size: M
type: feature
status: Done
issue: #79
depends_on: []
implements: [FR-007]
---

# E13-03 — Hide empty systems without losing carousel focus

## Files
ConsoleCarouselController.kt, ConsoleSwitcherView.kt, FilamentConsoleRenderer.kt, ConsoleCarouselControllerTest.kt, ConsoleSwitcherTest.kt, MainActivity.kt, DualDisplayLifecycleTest.kt, SettingsBackup.kt

## Interfaces
Switch visibility with X or touch. Persist and restore the filter, reconcile active system and model list and keep an empty library navigable.

## Acceptance Criteria
- [x] Switch visibility with X or touch. Persist and restore the filter, reconcile active system and model list and keep an empty library navigable. Verify: `./gradlew testDebugUnitTest --tests '*Console*'` → BUILD SUCCESSFUL.

## Not in scope
Device frame rate and UI sizing.
