# Product Requirements — dip/tyk

## Vision & Problem
Android handheld frontends (ES-DE, Daijishō) treat dual-screen clamshells like single-screen phones with flat 2D grids. **dip/tyk** uses both OLED displays of the AYN Thor as one cohesive dark minimalist 3D space: a studio desk up top (TV/console, wall shelf, laptop) and a tactile, Boxshelf-style 3D single-row game shelf down below—plus zero-friction local Wi-Fi ROM transfers.

## Non-Goals & Anti-Goals
- No bundled emulators, BIOS files, keys, or copyrighted ROMs (Obtainium handles emulator updates).
- No cloud accounts, telemetry, ads, or always-on background HTTP daemons.
- No multi-row cluttered grids or SaaS-style card chrome on the 3D shelf.

## Functional Requirements (Active Milestone: v0.1.0)
- **FR-001**: Dual-display host runs simultaneously on Android Display `0` (`1920×1080`, top) and Display `4` (`1240×1080`, bottom) via Android `Presentation` API, with a graceful single-screen fallback.
- **FR-002**: Top screen displays the dark minimalist 3D studio scene with 3 interactive lighting focus states (`tv`, `shelf`, `pc`)—no floating UI labels—and updates TV/console visuals when the active system changes.
- **FR-003**: Bottom screen renders a single-row 3D smoked-walnut shelf where the active game stays centered, supports smooth swipe/D-Pad/stick scrolling, and allows 360° free inspection of the selected case.
- **FR-004**: Physical case proportions adapt per console (GameCube/PS2 DVD, Switch slim red spine, 3DS white square, PS1 jewel case, SNES landscape box).
- **FR-005**: ROM scanner discovers games in `/sdcard/ROMs/<system>/` across the 11 installed emulators and caches official box art (Libretro Thumbnails / local cover overrides).
- **FR-006**: Pressing `A` (or tapping Play) launches the selected ROM directly in its configured Android emulator (`Dolphin`, `ARMSX2`, `DuckStation`, `PPSSPP`, `Flycast`, `Azahar`, `MelonDS`, `Eden`, `Vita3K`, `RetroArch`) via explicit Android Intents.
- **FR-007**: Selecting the TV/Console zone shows a minimalist system switcher on the bottom screen that updates the active console and filters the 3D shelf.
- **FR-008**: Selecting the Laptop zone starts an on-demand local HTTP **Wi-Fi Drop** server (port `8080`, stops automatically on exit) accepting drag-and-drop uploads from a PC browser, streaming files to disk, and auto-sorting them into `/sdcard/ROMs/<system>/` or `/sdcard/BIOS/` by extension.
- **FR-009**: Laptop zone provides 1-tap shortcuts to launch **Moonlight** (PC streaming) and **Obtainium** (emulator updates).

## Success Criteria
- **SC-001**: Cold launch to interactive dual-screen render on AYN Thor in < 2.5 s.
- **SC-002**: 60+ FPS smooth horizontal shelf scrolling and 360° case inspection on Snapdragon 8 Gen 2.
- **SC-003**: 1 GB+ ROM transfers via Wi-Fi Drop complete without OOM (< 64 MB heap delta) and appear on the shelf immediately after upload.
- **SC-004**: Full navigation possible using only the built-in `Odin Controller` (D-Pad, sticks, `A/B/X/Y`, `L1/R1`) OR bottom-screen touch.

## Open Assumptions (Sign-Off at Approval Gate)
- **Assumption 1**: `v0.1.0` targets the AYN Thor (Android 13, Display `0` + Display `4`, `/sdcard/ROMs/<system>/` layout already configured).
- **Assumption 2**: Top screen uses pre-rendered Cycles studio states (per console × 3 lighting states) with smooth cross-fades for true Cycles photorealism at 120 FPS and minimal battery drain; bottom screen uses real-time 3D WebGL2/Three.js (or Filament) for interactive shelf scrolling & 360° case inspection.
- **Assumption 3**: Screen-swap toggle (Top ↔ Bottom) is deferred to `v0.2.0` unless requested earlier.
