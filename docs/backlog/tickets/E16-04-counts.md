---
id: E16-04
epic: E16
epic_title: Polish and accessibility
milestone: v0.9.0
priority: P0
size: M
type: feature
status: Done
issue: #90
depends_on: []
implements: [FR-008]
---

# E16-04 — Use localized game and transfer counts

## Files
LauncherLanguageTest.kt, values/launcher_strings.xml, values-fr/launcher_strings.xml, MainActivity.kt

## Interfaces
Format zero, one and several files or games using Android quantity rules in English and French. Android lint must report zero errors.

## Acceptance Criteria
- [x] Format zero, one and several files or games using Android quantity rules in English and French. Android lint must report zero errors. Verify: `./gradlew testDebugUnitTest --tests '*LauncherLanguage*'` → BUILD SUCCESSFUL.

- [x] No Android lint errors. Verify: `./gradlew lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Wi-Fi Drop browser translation.
