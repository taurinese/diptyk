# Product Requirements — dip/tyk

## Vision & Problem
Android handheld frontends (ES-DE, Daijishō) treat dual-screen clamshells like single-screen phones with flat 2D grids. **dip/tyk** uses both OLED displays of the AYN Thor as one cohesive dark minimalist 3D space: a studio desk up top (TV/console, wall shelf, laptop) and a tactile, Boxshelf-style 3D single-row game shelf down below—plus zero-friction local Wi-Fi ROM transfers.

## Non-Goals & Anti-Goals
- No bundled emulators, BIOS files, keys, or copyrighted ROMs (Obtainium handles emulator updates).
- No cloud accounts, telemetry, ads, or always-on background HTTP daemons.
- No multi-row cluttered grids or SaaS-style card chrome on the 3D shelf.

## Functional Requirements (Thor target)
- **FR-001**: Dual-display host runs simultaneously on Android Display `0` (`1920×1080`, top) and Display `4` (`1240×1080`, bottom) via Android `Presentation` API, with safe detachment and reconnection.
- **FR-002**: Top screen displays the dark minimalist 3D studio scene with 3 interactive lighting focus states (`tv`, `shelf`, `pc`)—no floating UI labels—and updates TV/console visuals when the active system changes.
- **FR-003**: Bottom screen renders a single-row 3D smoked-walnut shelf where the active game stays centered, supports smooth swipe/D-Pad/stick scrolling, and allows 360° free inspection of the selected case. Search, filter and sort across systems, organize collections, distinguish editions and discs, and keep progress under user control. Never infer completion from playtime.
- **FR-004**: Physical case proportions adapt per console (GameCube/PS2 DVD, Switch slim red spine, 3DS white square, PS1 jewel case, SNES landscape box).
- **FR-005**: ROM scanner discovers games under configurable internal and microSD roots including `/sdcard/ROMs/<system>/` for all 22 registered systems and caches official box art (Libretro Thumbnails / local cover overrides). Prefer local artwork and corrections, support offline inspection and provide optional sound and vibration controls.
- **FR-006**: Pressing `A` (or tapping Play) launches the selected ROM directly in its configured Android emulator (`Dolphin`, `ARMSX2`, `DuckStation`, `PPSSPP`, `Flycast`, `Azahar`, `MelonDS`, `Eden`, `Vita3K`, `RetroArch`) via explicit Android Intents. Provide a choice of Android home app, installed games and apps, emulator preferences, usage estimates, last-game relaunch and a way back to Android settings.
- **FR-007**: Selecting the TV/Console zone shows a minimalist system switcher on the bottom screen that updates the active console and filters the 3D shelf.
- **FR-008**: Explicit activation in the Laptop zone starts an on-demand local HTTP **Wi-Fi Drop** server (port `8080`, stops automatically on exit) using a temporary pairing code and accepting drag-and-drop uploads from a PC browser, streaming files to disk, and auto-sorting them into `/sdcard/ROMs/<system>/` or `/sdcard/BIOS/` by extension.
- **FR-009**: Laptop zone provides 1-tap shortcuts to launch **Moonlight** (PC streaming) and **Obtainium** (emulator updates). Export and validate local settings and library metadata without ROMs, BIOS or credentials. Require a migration rehearsal and an approved signing key before release.
- **FR-010**: Keep private game notes, guides, maps and play statistics accessible offline. Offer optional in-game use of the second display without taking the display needed by a dual-screen game.

## Success Criteria
- **SC-001**: Cold launch to interactive dual-screen render on AYN Thor in < 2.5 s.
- **SC-002**: 60+ FPS smooth horizontal shelf scrolling and 360° case inspection on Snapdragon 8 Gen 2.
- **SC-003**: Multi-GB ROM transfers via Wi-Fi Drop complete without OOM (< 64 MiB heap delta) and appear on the shelf immediately after upload.
- **SC-004**: Full navigation possible using only the built-in `Odin Controller` (D-Pad, sticks, `A/B/X/Y`, `L1/R1`) or touch across the two screens.

## Additional release requirements
- Preserve existing files on duplicate, aborted or failed transfers. Allow explicit replacement or keeping both for individual uploads.
- Swap both content and input between screens and restore the last selection on return.
- Keep the 3D shelf as the primary view with quick access to 10,000 games, global search, favorites and recents.
- Support French and English, Android games and all 22 systems listed in AGENTS.md. Keep the launcher useful offline.
