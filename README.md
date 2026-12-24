# dip/tyk

A dark, minimalist dual-screen 3D frontend launcher for the **AYN Thor** on Android 13.

- **Top screen (`1920×1080`)**: A dark minimalist 3D studio desk (CRT/OLED TV + active console, floating game shelf, and Space-Black laptop) with lighting that follows the active zone and optional game screenshots on the TV.
- **Bottom screen (`1240×1080`)**: A single-row smoked-walnut 3D game shelf (Boxshelf-inspired) with authentic console case proportions, free 360° box inspection, console switcher, and an on-demand **Wi-Fi Drop** server.

| Top Screen — 3D Studio Hub | Bottom Screen — 3D Shelf |
| :---: | :---: |
| ![Top Screen Studio](./docs/media/top-screen-studio.png) | ![Bottom Screen Shelf](./docs/media/bottom-screen-shelf.png) |

## Quickstart (dev)

Use JDK 17, Android SDK 34 and a Thor with USB debugging enabled. Keep Android Home available while testing. Check [signature compatibility and backups](./docs/RELEASE.md) before updating an existing installation. If the certificate differs, stop and keep the old installation.

```bash
git clone --branch dev https://github.com/taurinese/diptyk.git
cd diptyk
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The last tagged release is **v0.3.1**. Development builds still report this version. Record the Git revision when reporting a bug. Features below refer to development builds.

## First session

1. Grant file access and choose library roots. Use system folders such as `/sdcard/ROMs/gc/`. Supply your own games and emulators. The laptop shows storage diagnostics and lets you change emulator preferences.
2. Switch zones with L1/R1 or tap the studio. On the TV, choose a system with the D-pad and A. X hides empty systems. The two screens can exchange roles.
3. Scroll with the left stick, D-pad or a swipe. A launches, X toggles a favorite, L2/R2 cycle filters and Y opens inspection. Rotate with the stick, D-pad or touch. During inspection, X or **Details** opens the local game sheet. Scroll with the D-pad or touch. B closes the sheet, then puts the case back.
4. Press START or tap the library control to search across systems. Use X or a long press on a result for game details.
5. For Wi-Fi Drop, open a session from the laptop on a trusted network. Scan the QR or enter the temporary code in a browser. HTTP transfers are unencrypted. Leaving the laptop ends the session. Imports use internal storage.
6. If a standalone game upload of at least 8 MiB loses its connection, keep the same tab and laptop session open. Select **Reprendre** after reconnecting. Up to four interrupted transfers can wait. Cancel or close Wi-Fi Drop to discard partial files. ZIP, BIOS and artwork uploads restart from the beginning.
7. To send a cover, match the game name exactly (for example `Demo.png` for `Demo.rvz`). PNG, JPEG and WebP files up to 4 MiB are supported for games in the internal system folders. Choose a system if two games match. To replace a cover, send the same image format and confirm. A manual artwork path takes priority.

The registry lists 22 systems. Emulator and core compatibility, display behavior and frame rates still require testing on the Thor. See [remaining validation](./docs/ROADMAP.md).

## Documentation

- [Product Requirements (PRD)](./docs/PRD.md)
- [Architecture & Decisions](./docs/ARCHITECTURE.md)
- [Backups, signing and Obtainium](./docs/RELEASE.md)
- [Roadmap](./docs/ROADMAP.md)
- [Backlog & Epics](./docs/backlog/EPICS.md)
- [Contributing](./CONTRIBUTING.md) · [Security](./SECURITY.md) · [Changelog](./CHANGELOG.md)

## License

[MIT](./LICENSE) © 2026 Enzo Taurines
