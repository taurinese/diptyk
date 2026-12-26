# Architecture — dip/tyk

## Module Boundaries & Directory Layout
- `app/src/main/java/dev/diptyk/launcher/`
  - `display/` — `MainActivity` (top display `0`), `BottomPresentation` (secondary display `4`), display-lifecycle listener
  - `state/` — Shared `LauncherState` (`StateFlow`: active zone `TV|SHELF|PC`, active console, secondary display connection) synchronizing both screens
  - `library/` — multi-root scanner and Room index, extension router, boxart cache & Libretro Thumbnails fetcher
  - `launch/` — Explicit Android `Intent` launchers per emulator package (`Dolphin`, `ARMSX2`, `DuckStation`, `PPSSPP`, `Flycast`, `Azahar`, `MelonDS`, `Eden`, `Vita3K`, `RetroArch`, `Moonlight`, `Obtainium`)
  - `wifidrop/` — On-demand embedded HTTP server (streaming multipart upload, extension auto-sort, minimal web drop UI)
  - `apps/` and `backup/` — Android app discovery and versioned settings documents
  - `ui/` — Top studio host + Bottom 3D shelf host + `Odin Controller` gamepad key/axis mapper
- `app/src/main/assets/` — Bundled Cycles studio renders (`studio/<console>_<state>.webp`) & 3D shelf viewer assets

## Decided Technical Choices (ADRs)
- **ADR-001 — Native Kotlin Dual-Display Shell**: Use Android `DisplayManager` + `Presentation` API in Kotlin so Display `0` (`1920×1080`) and Display `4` (`1240×1080`) run as one synchronized process with direct Android `Intent` launching and native gamepad input. Trade-off: requires Android SDK / Gradle build.
- **ADR-002 — Studio** uses pre-rendered Cycles lighting variants with cross-fades. The selected screenshot can be projected over the TV. New consoles can reuse a studio until dedicated art is ready.
- **ADR-003 — On-Demand Embedded HTTP Server for Wi-Fi Drop**: The laptop starts a local HTTP server on explicit request. Each session has a temporary code. ZXing Core 3.5.3 (Apache-2.0) encodes the LAN address and a URL fragment locally without a camera or a web service. Closing the laptop zone disconnects clients. Use a trusted network because HTTP does not encrypt payloads.
- **ADR-004 — Shelf** uses Filament and gltfio for Vulkan rendering of the active game cases. The interaction host can move to either display. Check memory use and frame timing on the Thor.
- **ADR-005 — Strict TDD & CI Quality Gates**: Every ticket is implemented Red → Green → Refactor (JUnit 5 + Robolectric), enforced by `.github/workflows/ci.yml` on `main` and `dev`.

## Simplicity Gate & Constraints
- Target hardware: **AYN Thor** (Snapdragon 8 Gen 2 / Adreno 740, Android 13, Display `0` 1920×1080 120 Hz, Display `4` 1240×1080 120 Hz, `Odin Controller` VID `0x2020` PID `0x0111`).
- Offline-first: launcher must work 100% offline once covers are cached.
- No abstraction layers without ≥ 2 concrete callers.

## User data and artwork
Game IDs link metadata, favorites, progress, sessions, per-console selection and the preferred regional edition. Local image overrides take precedence over cached Libretro covers. Missing art uses a generated fallback. A download is capped at 4 MiB. Local artwork paths stay on the device.

The Android document picker exports a versioned JSON allowlist. Edition preferences travel as group-key → game-id pairs under the exact key shape the library builds, so a restored choice is never resolved against ROMs that are currently absent. Choices whose id embeds a device path stay local: they are neither exported nor imported, and a restore that omits them does not remove them, while an explicit empty section clears every portable choice. The scanner's duplicate-disambiguation ids (`<system>:@/absolute/path`, optionally suffixed `#<n>`) are device-local wherever they appear: export keeps them out of the document — keys, scalar values, set members and edition choices included — and reports how many distinct ids were skipped; restoring a legacy document that carries them validates it fully first, restores every portable reference, skips the device-local ones with a reported count, and never erases the local-only data they describe. Restore validates the document before writing each preferences file in sequence. The writes are not a cross-file transaction. Keep a separate copy before restoring. See [release preparation](RELEASE.md).

A document is capped at 8 MiB of UTF-8, measured against a dense library: 10,000 favorites with launch times and playtime export to 1.6 MB, and 10,000 metadata records with a 340-character description each export to 5.9 MB. The read buffer grows with the payload — a small document never allocates the cap — and stops one byte past it, so an oversized stream is reported instead of read. Decoding is strict and invalid UTF-8 fails the restore. Size is measured in UTF-8 bytes before parsing. Keys and set members are counted while the document is parsed, not after a whole tree exists: 50,000 setting keys and 20,000 members per set are unchanged, and an aggregate member budget bounds larger documents. A document at or under the previous 1 MiB cap keeps the limits it had — its member budget is derived from its own size, three bytes per member at the minimum — so a restore that worked before still works; a document past that cap, which no earlier version accepted, may carry at most 100,000 members in total.

## Import durability and tests
Each file is staged on its destination volume. A complete multipart trailer or the ZIP entry size and CRC must validate before publication. Atomic replacement is opt-in for individual files. ZIP imports keep the first successful copy and skip collisions. Transactions are per file, so an error in a later entry can leave earlier imports available.

The Gradle test task runs JUnit Jupiter and Vintage together to keep the existing JUnit 4 Robolectric suite discoverable. These EPL-2.0 test dependencies add no APK code.

## Screen roles and removable storage
DisplaySwapPlanner maps studio and interaction roles onto the two physical screens. MainActivity destroys mismatched surfaces before creating new ones. InteractionSurfaceHost owns the shelf, carousel and laptop together, including their renderer lifetimes. The saved screen preference drives the assignment at startup.

The optional game journal uses a private, non-focusable activity on display 4. The launcher requests it before starting a single-screen game. The activity can outlive the launcher presentation during play. A per-launch identifier ties the surface to its in-memory note. Returning to the launcher, losing the display or failing to launch the game ends ownership. DS and 3DS keep both panels.

StorageRoots keeps an ordered list of paths. Scans deduplicate canonical paths and ignore symlinks below configured roots. A serialized scan and short debounce coalesce bursts of import notifications. Removable roots are for reading. Wi-Fi Drop still writes to internal storage.

## Shelf window
The camera stays near the origin while a ring of nine reusable slots follows the selection. GLB instances share one asset per case format. Two off-thread decoders feed the render thread, downsampling covers and cancelling requests on rebind. Idle frames skip rendering. Device measurements are still required.

## Local index
Room 2.6.1 (AndroidX, Apache-2.0) manages a rebuildable SQLite index. The compiler runs only during the build. Read a snapshot for exactly the selected folders, then walk storage off the UI thread and update only changed rows in one transaction. Explicit migrations keep the snapshot. Favorites and user decisions stay outside the file cache.

## Additional platforms
Master System, Neo Geo, PC Engine and Arcade use original neutral GLB models and share an existing CRT studio until dedicated renders are available. Run `python3 tools/generate_neutral_glb.py --check` to verify the generated assets. Arcade is a platform group rather than a manufacturer. Neo Geo and Arcade share FBNeo but use separate folders and cases.
