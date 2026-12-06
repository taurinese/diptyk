---
id: E9-01
epic: E9
epic_title: Batch Wi-Fi Drop & Auto-Unzip
milestone: v0.3.1
priority: P1
size: S
type: feature
status: Done
depends_on: [E4-01]
implements: [FR-008]
---

# E9-01 — Multi-file drag-and-drop batch queue in Wi-Fi Drop web UI

## Context
Uploading ROMs one by one over Wi-Fi Drop is tedious when populating a library. Upgrading the embedded web UI with a real multi-file drag-and-drop dropzone and a sequential upload queue with per-file and overall progress makes transferring batches effortless from any desktop browser.

## Files
- Modify: `app/src/main/java/dev/diptyk/launcher/wifidrop/WifiDropServer.kt`
- Modify: `app/src/test/java/dev/diptyk/launcher/wifidrop/RomExtensionRouterTest.kt`

## Interfaces
- Consumes: Browser `FileList` (drag-and-drop or `<input type="file" multiple>`)
- Produces: Sequential `POST /upload` queue with per-file status & progress feedback

## Acceptance Criteria
- [ ] Wi-Fi Drop web UI serves `<input type="file" multiple>` and a drag-and-drop batch zone with sequential queue logic — Verify: `./gradlew testDebugUnitTest --tests "*RomExtensionRouterTest"` → `BUILD SUCCESSFUL`

## Not in scope
- Parallel multi-connection uploads (sequential streaming keeps disk I/O and RAM low on handhelds).

## Review Focus
- Keep the embedded HTML/JS self-contained with zero external CDN dependencies.

## Log
