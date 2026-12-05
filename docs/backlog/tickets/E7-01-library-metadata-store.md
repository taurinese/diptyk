---
id: E7-01
epic: E7
epic_title: Favorites, Recents & Playtime
milestone: v0.3.0
priority: P1
size: S
type: feature
status: Done
depends_on: [E2-01]
implements: [FR-005]
---

# E7-01 — Persist favorites, recently played, and play-time per game

## Context
Users need quick access to their favorite games, recently launched titles, and accumulated play-time across launcher restarts, stored locally offline with zero database bloat.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/state/LibraryMetadataStore.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/state/LibraryMetadataStoreTest.kt`

## Interfaces
- Consumes: `GameEntry.id`, Android `SharedPreferences`
- Produces: `toggleFavorite(gameId)`, `isFavorite(gameId)`, `recordLaunch(gameId, timestampMs)`, `addPlaytime(gameId, durationMs)`, `formatPlaytime(durationMs)`

## Acceptance Criteria
- [ ] Favorites, recent timestamps, and cumulative playtime persist cleanly across store instances and format cleanly (e.g. `12 min`, `2h 15m`) — Verify: `./gradlew testDebugUnitTest --tests "*LibraryMetadataStoreTest"` → `BUILD SUCCESSFUL`

## Not in scope
- Cloud sync or RetroAchievements integration.

## Review Focus
- Guard against negative or absurd session durations (e.g. clock jumps) when recording playtime on resume.

## Log
