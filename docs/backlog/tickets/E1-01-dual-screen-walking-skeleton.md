---
id: E1-01
epic: E1
epic_title: Dual-Screen Walking Skeleton
milestone: v0.1.0
priority: P0
size: M
type: feature
status: Todo
depends_on: []
implements: [FR-001]
issue: null
---

# E1-01 — Build & run dual-display walking skeleton on AYN Thor

## Context
Establishes the minimal Kotlin Android Gradle project (`dev.diptyk.launcher`) that compiles cleanly and attaches simultaneously to Display `0` (`1920×1080`) and Display `4` (`1240×1080`) via Android's `Presentation` API.

## Files
- Create: `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/dev/diptyk/launcher/display/MainActivity.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/display/BottomPresentation.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/state/LauncherState.kt`

## Interfaces
- Consumes: Android `DisplayManager.DISPLAY_CATEGORY_PRESENTATION`
- Produces: `LauncherState` (`StateFlow<UiState>`), `BottomPresentation(context, display, state)`

## Acceptance Criteria
- [ ] Debug APK compiles with zero errors — Verify: `./gradlew assembleDebug` → `BUILD SUCCESSFUL`
- [ ] App launches on Display `0` and attaches `BottomPresentation` on Display `4` on AYN Thor — Verify: device: `adb.exe shell dumpsys window displays` shows `dev.diptyk.launcher` active on Display 0 and Display 4
- [ ] Closing/disconnecting secondary display does not crash the app — Verify: `./gradlew testDebugUnitTest` → `BUILD SUCCESSFUL`

## Not in scope
- 3D shelf rendering, ROM scanning, or Wi-Fi Drop server.

## Review Focus
- Display `4` lifecycle on clamshell sleep/wake (`onDisplayRemoved` / `onDisplayAdded`).

## Log
