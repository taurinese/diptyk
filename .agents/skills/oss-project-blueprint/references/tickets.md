# Ticket Specification & Slicing Guide

## Canonical Ticket Template (`docs/backlog/tickets/<ID>-<slug>.md`)

```markdown
---
id: E1-01
epic: E1
epic_title: Walking Skeleton
milestone: v0.1.0
priority: P0
size: S
type: feature
status: Todo
depends_on: []
implements: [FR-001]
issue: null
---

# E1-01 — Render static 3D shelf on target device

## Context
1–2 sentences explaining why this slice exists and what user-visible outcome it delivers.

## Files
- Create: `app/src/main/...`
- Modify: `app/build.gradle.kts`
- Test: `app/src/test/...`

## Interfaces
- Consumes: `DisplayManager` (Android display 0 & 4)
- Produces: `DualScreenHost.attachBottom(view)`

## Acceptance Criteria
- [ ] APK compiles cleanly — Verify: `./gradlew assembleDebug` → `BUILD SUCCESSFUL`
- [ ] Bottom screen renders shelf at 1240×1080 — Verify: device: `adb shell screencap -d 4` shows shelf (attach screenshot)

## Not in scope
- Scrolling, game launching, or cover scraping (handled in E2).

## Review Focus
- Display 4 disconnects when clamshell closes → verify graceful fallback.

## Log
<!-- Append-only: YYYY-MM-DD Status: note -->
```

## Sizing Rules (Scope, Never Hours)
- **S**: ≤ 3 files touched, 0 new architectural concepts, finishes cleanly in 1 session.
- **M**: ≤ 8 files touched, ≤ 1 new concept, finishes cleanly in 1 session.
- **L**: **Forbidden to execute.** Must be split into S/M vertical slices before work starts.

## Vertical Slice vs Horizontal Layer (Good vs Bad)
- **BAD (Horizontal layers)**:
  - `E2-01 Create Game database schema`
  - `E2-02 Create GameRepository`
  - `E2-03 Build shelf UI`
  *(Nothing works end-to-end until E2-03; cannot test or demo E2-01/E2-02 independently.)*
- **GOOD (Vertical slices)**:
  - `E2-01 Scan /sdcard/ROMs/gc and display GameCube titles on shelf`
  - `E2-02 Launch selected GameCube ROM directly in Dolphin via Android Intent`
  - `E2-03 Fetch and cache official 3D box art onto shelf cases`
  *(Every single ticket ships a working, demoable user capability.)*

## Invariants Checked by `scripts/backlog.py lint`
1. Unique `id` across all ticket files.
2. Valid `status` (`Todo | In Progress | Blocked | Done | Dropped`), max 1 `In Progress`.
3. Valid `size` (`S` or `M`; `L` fails lint).
4. All `depends_on` IDs exist and form a DAG (no cycles).
5. Every AC line includes `Verify:`.
6. `## Not in scope` is present and non-empty.
7. No `TBD` or `[NEEDS CLARIFICATION]` markers remain.
8. If `docs/PRD.md` defines `FR-xxx` IDs, every `FR-xxx` is referenced by at least one ticket's `implements`.
