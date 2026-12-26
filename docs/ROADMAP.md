# dip/tyk roadmap

The release target is AYN Thor on Android 13. A milestone requires device evidence before public release.

- v0.3.1 is the last tagged baseline. E10 on dev tracks v0.3.2 and still builds with the v0.3.1 version name.
- v0.4.0 — Safe transfers, explicit pairing, configurable storage, display swap, recovery and lifecycle.
- v0.5.0 — Room index, incremental scans and bounded Filament resources for 10,000 entries.
- v0.6.0 — Global search and filters, collections, progress, editions and multi-disc sets.
- v0.7.0 — Resume, 22 systems, Android apps, emulator settings and portable backups.
- v0.8.0 — Editable artwork and metadata, studio reactions and offline defaults.
- v0.9.0 — French and English, optional sound and haptics, accessibility and battery checks.
- v1.0.0 — Thor validation, migration rehearsal, signed APK, GitHub Releases and Obtainium.
- v1.1.0 — Offline per-game journal, guides, interactive maps, statistics and optional second-screen companion.
- v1.2.0 — Automatic metadata and artwork matching with manual overrides, including case backs and spines.
- v1.3.0 — Customizable studio, lighting and transitions.
- v1.4.0 — Steam library shortcuts, GameNative and PC streaming integrations.

Other devices and a dedicated single-screen interface are deferred. No gameplay video, music, telemetry or required accounts.

## Remaining validation and implementation

- **Transfers** — Verify cancellation, duplicates and multi-GB heap growth on the Thor. The laptop lists the last 30 received files. Verify same-session resume for large individual games. Cross-session resume remains open. Archive extraction currently handles ZIP.
- **Library** — Check scan speed and memory with 10,000 entries on internal and removable storage. Regional edition grouping, preferred editions and native emulator resume are incomplete.
- **Studio** — Check both screen assignments, input, 60 FPS inspection, cold start below 2.5 seconds and battery use. Dedicated renders for the four new systems and additional artwork types remain open.
- **Daily use** — Verify all installed emulator targets, Android games, language coverage, home recovery and backup restoration. Follow [release preparation](RELEASE.md) before any signing or publication.
