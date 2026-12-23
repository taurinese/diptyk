# dip/tyk

A dark, minimalist dual-screen 3D frontend launcher for Android clamshell handhelds (built first for the **AYN Thor**).

- **Top screen (`1920×1080`)**: A dark minimalist 3D studio desk (CRT/OLED TV + active console, floating game shelf, and Space-Black laptop) where **lighting alone** signals the active zone.
- **Bottom screen (`1240×1080`)**: A single-row smoked-walnut 3D game shelf (Boxshelf-inspired) with authentic console case proportions, free 360° box inspection, console switcher, and an on-demand **Wi-Fi Drop** server.

| Top Screen — 3D Studio Hub | Bottom Screen — 3D Shelf |
| :---: | :---: |
| ![Top Screen Studio](./docs/media/top-screen-studio.png) | ![Bottom Screen Shelf](./docs/media/bottom-screen-shelf.png) |

## Quickstart (Dev)

```bash
git clone https://github.com/taurinese/diptyk.git
cd diptyk
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

> Status: **v0.3.1 tagged · v0.4.0 in development** — see [ROADMAP.md](./docs/ROADMAP.md) and [EPICS.md](./docs/backlog/EPICS.md).

## Documentation

- [Product Requirements (PRD)](./docs/PRD.md)
- [Architecture & Decisions](./docs/ARCHITECTURE.md)
- [Roadmap](./docs/ROADMAP.md)
- [Backlog & Epics](./docs/backlog/EPICS.md)
- [Contributing](./CONTRIBUTING.md) · [Security](./SECURITY.md) · [Changelog](./CHANGELOG.md)

## License

[MIT](./LICENSE) © 2026 Enzo Taurines
