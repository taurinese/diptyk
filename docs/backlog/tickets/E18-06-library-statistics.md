---
id: E18-06
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P1
size: M
type: feature
status: Todo
issue: 137
depends_on: [E18-01]
implements: [FR-010]
---

# E18-06 — Explore local play statistics in the library

## Files
LibraryBrowser.kt, LibraryStatistics.kt, statistics dialog and tests.

## Interfaces
A bilingual library action shows total estimated playtime, games launched, most-played games and breakdown by system from existing local metadata. Include a clear empty state and label estimates.

## Acceptance Criteria
- [ ] Cover 10,000 entries, unknown values, ties and filtered views. Avoid blocking UI during aggregation. Verify: `./gradlew testDebugUnitTest --tests '*Statistics*' --tests '*LibraryBrowser*'` → BUILD SUCCESSFUL.
- [ ] Preserve the rest of the app. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Telemetry, guessing completion or historical per-session data.
