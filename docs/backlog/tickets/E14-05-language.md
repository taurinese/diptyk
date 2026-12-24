---
id: E14-05
epic: E14
epic_title: Daily use
milestone: v0.7.0
priority: P0
size: M
type: feature
status: Done
issue: #63
depends_on: []
implements: [FR-003]
---

# E14-05 — Choose French, English or the system locale on both displays

## Files
LauncherLanguage.kt, LauncherLanguageTest.kt, launcher_strings.xml (en/fr), BottomShelfView.kt, ShelfFilter.kt, LaptopZoneView.kt, MainActivity.kt

## Interfaces
Translate the shelf and laptop settings, including accessibility hints, and keep the selected language across display contexts and restarts.

## Acceptance Criteria
- [x] Translate the shelf and laptop settings, including accessibility hints, and keep the selected language across display contexts and restarts. Verify: `./gradlew testDebugUnitTest --tests '*LauncherLanguage*'` → BUILD SUCCESSFUL.

## Not in scope
Translations for subdialogs and network status messages.
