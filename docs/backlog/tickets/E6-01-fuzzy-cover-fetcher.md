---
id: E6-01
epic: E6
epic_title: Smart Boxart & Live Cover Pipeline
milestone: v0.3.0
priority: P1
size: M
type: feature
status: Todo
depends_on: [E2-01]
implements: [FR-005]
---

# E6-01 — Fuzzy ROM title matching & async Libretro boxart fetcher

## Context
ROM filenames often vary in region tags (`(Europe)`, `(USA)`, `(Rev 1)`, `(Disc 1)`) or punctuation (`_` vs `:`), causing exact Libretro Thumbnails lookups to miss. Normalizing candidate titles and fetching official boxart asynchronously on `Dispatchers.IO` maximizes automatic cover hit rate without blocking UI startup.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/library/CoverFetcher.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/library/CoverCache.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/library/CoverFetcherTest.kt`

## Interfaces
- Consumes: `GameEntry`, `SystemRegistry`, `CoverCache`
- Produces: `CoverFetcher.candidateNames(rawFileName)`, `CoverFetcher.fetchMissingCovers(games, onCoverReady)`

## Acceptance Criteria
- [ ] Candidate generator strips/reorders region & disc tags and produces prioritized Libretro URLs cleanly — Verify: `./gradlew testDebugUnitTest --tests "*CoverFetcherTest"` → `BUILD SUCCESSFUL`
- [ ] Missing covers download asynchronously to disk cache and invoke `onCoverReady` without blocking the main thread — Verify: `./gradlew testDebugUnitTest --tests "*CoverFetcherTest"` → `BUILD SUCCESSFUL`

## Not in scope
- External API keys (ScreenScraper / SteamGridDB).

## Review Focus
- Deduplicate concurrent downloads for the same game and respect short HTTP timeouts so offline startup stays instant.

## Log
