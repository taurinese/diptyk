---
id: E4-01
epic: E4
epic_title: Laptop Zone (Wi-Fi Drop & Tools)
milestone: v0.1.0
priority: P1
size: M
type: feature
status: Todo
depends_on: [E1-02, E2-01]
implements: [FR-008]
issue: null
---

# E4-01 — On-demand streaming Wi-Fi Drop HTTP server with auto-sort

## Context
Selecting the Laptop zone starts an embedded HTTP server on port `8080` (stopping automatically on exit) that serves a clean drag-and-drop upload page to any PC on the local Wi-Fi, streams multi-GB ROMs directly to disk, auto-sorts by extension into `/sdcard/ROMs/<system>/` or `/sdcard/BIOS/`, and refreshes the 3D shelf live.

## Files
- Create: `app/src/main/java/dev/diptyk/launcher/wifidrop/WifiDropServer.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/wifidrop/RomExtensionRouter.kt`
- Create: `app/src/main/java/dev/diptyk/launcher/ui/LaptopZoneView.kt`
- Create: `app/src/test/java/dev/diptyk/launcher/wifidrop/RomExtensionRouterTest.kt`

## Interfaces
- Consumes: LAN IPv4 address from Android `ConnectivityManager`, HTTP multipart streams on `:8080`
- Produces: `WifiDropServer.start()/stop()`, `Flow<TransferEvent>`, routed files in `/sdcard/ROMs/<system>/`

## Acceptance Criteria
- [ ] Extension router accurately maps `.rvz`, `.nsp`, `.xci`, `.cci`, `.nds`, `.gba`, `.sfc`, `.bin` and prompts for ambiguous `.chd` targets — Verify: `./gradlew testDebugUnitTest --tests "*RomExtensionRouterTest"` → `BUILD SUCCESSFUL`
- [ ] Uploading a 500 MB+ test file from PC browser via `curl -F` streams cleanly without OOM and triggers immediate shelf refresh — Verify: device: `curl -F "file=@test.rvz" http://<thor-ip>:8080/upload` returns `200 OK` and file appears in `/sdcard/ROMs/gc/`
- [ ] Leaving the Laptop zone stops the HTTP server and closes port `8080` — Verify: `curl http://<thor-ip>:8080` returns connection refused after leaving zone

## Not in scope
- Authentication, internet exposure, or background foreground-service uploads.

## Review Focus
- Sanitize uploaded filenames against path traversal (`../`) before writing to `/sdcard/`.

## Log
