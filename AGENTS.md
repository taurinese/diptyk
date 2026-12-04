# AGENTS.md — dip/tyk

Project facts only. For planning, slicing, and execution rules, see [.agents/skills/oss-project-blueprint/SKILL.md](./.agents/skills/oss-project-blueprint/SKILL.md) and [docs/backlog/EPICS.md](./docs/backlog/EPICS.md).

## Commands
- Validate backlog: `python3 .agents/skills/oss-project-blueprint/scripts/backlog.py lint`
- Render epics board: `python3 .agents/skills/oss-project-blueprint/scripts/backlog.py render`
- Next ready ticket: `python3 .agents/skills/oss-project-blueprint/scripts/backlog.py next`
- Pre-push safety check: `bash .agents/skills/oss-project-blueprint/scripts/preflight.sh`
- Build debug APK *(once E1-01 lands)*: `./gradlew assembleDebug`
- Unit tests *(once E1-01 lands)*: `./gradlew testDebugUnitTest`
- Install on Thor: `adb.exe install -r app/build/outputs/apk/debug/app-debug.apk`

## Hardware & Project Constraints
- Target device: **AYN Thor** (Android 13, Snapdragon 8 Gen 2, Display `0` = `1920×1080`, Display `4` = `1240×1080`).
- 3D engine: **Google Filament** (Vulkan PBR, `filament-android` + `gltfio-android`) on Display `4`; Cycles WebP lighting states on Display `0`.
- Engineering discipline: **Strict TDD** (write failing JUnit5 / Robolectric tests first → implement → refactor; all tests must pass in CI before merge).
- Controller: `Odin Controller` (`vendor=0x2020`, `product=0x0111`).
- ROM paths: `/sdcard/ROMs/{nes,snes,gb,gbc,gba,n64,nds,n3ds,gc,wii,switch,psx,ps2,psp,psvita,dreamcast,megadrive,mastersystem,saturn,arcade,neogeo,pcengine}` and `/sdcard/BIOS/`.
- Never commit ROMs, BIOS files, private LAN IPs, or third-party GPL code.
