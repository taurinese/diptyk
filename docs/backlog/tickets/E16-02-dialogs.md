---
id: E16-02
epic: E16
epic_title: Polish and accessibility
milestone: v0.9.0
priority: P0
size: M
type: feature
status: Done
issue: #85
depends_on: []
implements: [FR-009]
---

# E16-02 — Localize storage, backup, app drawer and laptop diagnostics

## Files
StorageRoots.kt, AndroidAppsDialog.kt, BackupDocuments.kt, MainActivity.kt, launcher_strings.xml (en/fr), LauncherLanguageTest.kt

## Interfaces
Show the selected language across the permission dialog, Android drawer, local backup actions and launcher diagnostics. Keep user-supplied names untouched.

## Acceptance Criteria
- [x] Show the selected language across the permission dialog, Android drawer, local backup actions and launcher diagnostics. Keep user-supplied names untouched. Verify: `./gradlew testDebugUnitTest --tests '*LauncherLanguage*'` → BUILD SUCCESSFUL.

## Not in scope
Third-party messages and Wi-Fi Drop browser translation.
