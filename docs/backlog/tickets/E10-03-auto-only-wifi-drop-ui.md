---
id: E10-03
epic: E10
epic_title: 3D Shelf Polish, Console Prompts & Auto Wi-Fi Drop
milestone: v0.3.2
priority: P1
size: S
type: feature
status: Done
depends_on: [E9-02]
implements: [FR-008]
---

# E10-03 — Always-auto Wi-Fi Drop routing with per-file disambiguation for ambiguous ROMs

## Context
Removing the global target dropdown from the Wi-Fi Drop web page prevents accidentally routing DS ROMs into 3DS (or vice versa). Every upload uses automatic extension routing (including inside `.zip` archives), while ambiguous files (`.chd`/`.iso` returning `409 Conflict`) render inline per-file system picker buttons right on that queue row.

## Files
- Modify: `app/src/main/java/dev/diptyk/launcher/wifidrop/WifiDropServer.kt`
- Modify: `app/src/test/java/dev/diptyk/launcher/wifidrop/RomExtensionRouterTest.kt`

## Interfaces
- Consumes: `POST /upload` automatic routing + `409 Conflict` `candidates` array
- Produces: Clean auto-routing web UI with inline per-file disambiguation buttons and `display:block` dropzone fix

## Acceptance Criteria
- [ ] Wi-Fi Drop web UI removes the global system `<select>` dropdown, keeps `.dropzone` as `display:block`, and renders inline candidate buttons on `409` responses — Verify: `./gradlew testDebugUnitTest --tests "*RomExtensionRouterTest"` → `BUILD SUCCESSFUL`

## Not in scope
- Server-side multi-file zip archive splitting.

## Review Focus
- Keep the web UI dark minimalist, responsive, and zero-dependency.

## Log
