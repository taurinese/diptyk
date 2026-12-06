---
id: E9-02
epic: E9
epic_title: Batch Wi-Fi Drop & Auto-Unzip
milestone: v0.3.1
priority: P1
size: M
type: feature
status: Done
depends_on: [E9-01]
implements: [FR-008]
---

# E9-02 — Streaming auto-unzip & automatic system routing for .zip ROM uploads

## Context
Many ROMs (especially 3DS `.3ds`/`.cci`, GameCube `.rvz`, PS2 `.chd`, DS `.nds`) arrive as `.zip` archives that standalone emulators like Azahar cannot read directly. Auto-extracting uploaded `.zip` archives on the Thor, inspecting the inner ROM extension to route directly to `/sdcard/ROMs/<system>/`, and deleting the temporary `.zip` makes batch dropping seamless.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/wifidrop/ZipRomExtractor.kt`
- Modify: `app/src/main/java/dev/diptyk/launcher/wifidrop/WifiDropServer.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/wifidrop/ZipRomExtractorTest.kt`

## Interfaces
- Consumes: Uploaded `.zip` temporary file + optional explicit `target` system
- Produces: Extracted ROM file(s) routed to `/sdcard/ROMs/<system>/` with Zip-Slip sanitization and automatic cleanup of the `.zip` archive

## Acceptance Criteria
- [ ] `.zip` containing a `.3ds` or `.nds` ROM auto-extracts to `/sdcard/ROMs/n3ds/` or `/sdcard/ROMs/nds/`, deletes the temporary `.zip`, and rejects Zip-Slip (`../`) entries — Verify: `./gradlew testDebugUnitTest --tests "*ZipRomExtractorTest"` → `BUILD SUCCESSFUL`
- [ ] Uploading a `.zip` containing a `.3ds` ROM via `POST /upload` auto-routes to `ROMs/n3ds/` and triggers library refresh — Verify: `./gradlew testDebugUnitTest --tests "*RomExtensionRouterTest"` → `BUILD SUCCESSFUL`

## Not in scope
- `.7z` or `.rar` decompression (pure JDK `ZipInputStream` keeps APK dependency-free).

## Review Focus
- Defend strictly against Zip-Slip path traversal and keep explicit `psvita` `.zip` archives intact when targeted directly.

## Log
