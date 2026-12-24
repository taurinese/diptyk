---
id: E13-02
epic: E13
epic_title: Library navigation
milestone: v0.6.0
priority: P0
size: M
type: feature
status: Done
issue: #70
depends_on: []
implements: [FR-005]
---

# E13-02 — Group local playlists and verified disc tracks during discovery

## Files
RomScanner.kt, DiscReferences.kt, SystemRegistry.kt, DiscDiscoveryTest.kt, LibraryIndexTest.kt

## Interfaces
Index valid M3U playlists for PSX, Saturn and Dreamcast and group only verified references without modifying disk contents. Restore individual entries when the playlist disappears.

## Acceptance Criteria
- [x] Index valid M3U playlists for PSX, Saturn and Dreamcast and group only verified references without modifying disk contents. Restore individual entries when the playlist disappears. Verify: `./gradlew testDebugUnitTest --tests '*library*'` → BUILD SUCCESSFUL.

## Not in scope
External player support, cross-folder parent references, and regional editions.
