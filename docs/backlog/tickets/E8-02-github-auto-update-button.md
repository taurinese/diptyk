---
id: E8-02
epic: E8
epic_title: Home Launcher, Screen Swap & Auto-Update
milestone: v0.3.0
priority: P2
size: S
type: feature
status: Todo
depends_on: [E8-01]
implements: [FR-009]
---

# E8-02 — In-app GitHub Releases Auto-Update button in Laptop zone settings

## Context
Adds a clean 1-tap **Auto-Update** action in the Laptop zone settings that queries `https://api.github.com/repos/taurinese/diptyk/releases/latest`, compares the published SemVer tag against the running app version, downloads the `.apk` asset if a newer release exists, and opens Android's package installer via `FileProvider`.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/update/AppUpdateChecker.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/dev/diptyk/launcher/ui/LaptopZoneView.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/update/AppUpdateCheckerTest.kt`

## Interfaces
- Consumes: GitHub Releases latest JSON API, `FileProvider`
- Produces: `AppUpdateChecker.isNewer(remoteTag, currentVersion)`, `AppUpdateChecker.parseReleaseJson(json)`, `AppUpdateChecker.checkForUpdate(currentVersion)`

## Acceptance Criteria
- [ ] SemVer comparison and GitHub Releases JSON parsing accurately detect newer APK releases, up-to-date state, and no-release (`404`) state cleanly — Verify: `./gradlew testDebugUnitTest --tests "*AppUpdateCheckerTest"` → `BUILD SUCCESSFUL`
- [ ] Tapping Auto-Update in Laptop zone reports status cleanly ("Déjà à jour", "Aucune release publiée", or launches APK install intent when newer) — Verify: `./gradlew testDebugUnitTest --tests "*AppUpdateCheckerTest"` → `BUILD SUCCESSFUL`

## Not in scope
- Background periodic update polling or silent root installs.

## Review Focus
- Validate downloaded APK URLs belong strictly to `https://github.com/` or `https://objects.githubusercontent.com/` and declare `REQUEST_INSTALL_PACKAGES` cleanly.

## Log
