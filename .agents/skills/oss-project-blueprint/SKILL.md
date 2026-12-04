---
name: oss-project-blueprint
description: >-
  Plan, document, slice into vertical Epics/Tickets, verify, and execute software projects
  ready for public open-source GitHub hosting. Use when bootstrapping a new project,
  structuring a prototype/brownfield repo, adding or splitting tickets, executing the
  next backlog ticket, or syncing a backlog to GitHub Issues.
---

# Open-Source Project Blueprint (v2)

Disciplined, anti-slop workflow for turning an idea or prototype into a clean, public,
open-source GitHub repository and shipping it ticket by ticket.

## 1. Choose a Mode

| Mode | When to trigger | Load first |
| :--- | :--- | :--- |
| **`inventory`** | Existing files/prototypes/assets, no git or messy repo | [execution-and-oss.md](./references/execution-and-oss.md) + `scripts/preflight.sh` |
| **`bootstrap`** | New or inventoried project needing docs + v0.1 backlog + OSS files | [templates.md](./references/templates.md), [tickets.md](./references/tickets.md) |
| **`plan`** | Adding, splitting, or amending tickets after scope changes | [tickets.md](./references/tickets.md) |
| **`next`** | Resuming work or executing the next ready ticket | Run `scripts/backlog.py next` + `git log -5` (do NOT re-read all docs) |
| **`sync`** | Pushing tickets to GitHub Issues / Milestones | [execution-and-oss.md](./references/execution-and-oss.md) + `scripts/gh_sync.py --dry-run` |

## 2. Scale to Project Size (Anti-Ceremony)

Pick **one** tier during `bootstrap` (do not over-document small tools):
- **Small** (script / weekend tool): `README.md`, `LICENSE`, `.gitignore`, `AGENTS.md`, flat ticket list (no `PRD.md` / `ROADMAP.md`).
- **Medium** (standard app / launcher — default): `README.md`, `docs/PRD.md`, `docs/ARCHITECTURE.md`, `docs/ROADMAP.md`, `docs/backlog/` (v0.1 tickets only), full OSS scaffolding + CI.
- **Large** (multi-contributor / multi-service): Medium + `docs/adr/` (MADR), `CODE_OF_CONDUCT.md`, `dependabot.yml`.

## 3. State Model (Single Source of Truth)

- **Pre-GitHub sync**: Ticket YAML frontmatter (`docs/backlog/tickets/*.md`) is the **only** source of status. `docs/backlog/EPICS.md` is **generated** by `scripts/backlog.py render` — never hand-edit statuses in `EPICS.md`.
- **Post-GitHub sync**: Once synced with user approval, **GitHub Issues** own live status & discussion; ticket files keep the frozen spec + `issue: #N`. Never maintain status in two places.
- Allowed statuses: `Todo | In Progress | Blocked | Done | Dropped`. At most **one** ticket `In Progress` at a time.

## 4. Non-Negotiable Rules

### Planning & Docs
1. **Look before you ask**: Inspect existing code/prototypes/assets first; ask at most 3 alignment questions only if answers change what gets built.
2. **No invented facts**: Never invent author names, emails, benchmarks, or undecided ADRs. Mark unknowns as `[NEEDS CLARIFICATION: ...]` and resolve all before generating tickets.
3. **Length budgets**: `README.md` ≤ 120 lines (pitch, screenshot, quickstart <5 cmds, links — never duplicate PRD/ROADMAP), `PRD.md` ≤ 150 lines, `ARCHITECTURE.md` ≤ 150 lines, `ROADMAP.md` ≤ 60 lines. Delete empty sections instead of padding.
4. **Vertical slices + Walking skeleton**: Every ticket delivers a user- or dev-visible outcome end-to-end (only `type: chore` may be pure tooling). `E1-01` must build, run, and render on the real target.
5. **Current milestone only**: Write full tickets **only** for the active milestone (`v0.1.0`). Later milestones stay 1-line epics in `ROADMAP.md`.
6. **Traceable & self-contained tickets**: Every ticket declares `implements: [FR-xxx]`, `Files`, `Interfaces` (consumes/produces), `Not in scope`, and `Verify:` (exact command + expected output, or named device check) on **every** acceptance criterion.
7. **Scope sizing (no hours)**: `S` (≤3 files, 0 new concepts) or `M` (≤8 files, ≤1 new concept). Any `L` ticket **must be split** before execution.

### Execution & Safety
8. **Validate before approval**: Run `python3 scripts/backlog.py lint` and `render` before presenting the blueprint to the user.
9. **Approval gates**: Pause for explicit user sign-off (a) after brownfield `inventory`, (b) after `bootstrap` docs + v0.1 backlog, and (c) before any `git push`, `gh` write, or public-visibility change.
10. **`Done` requires evidence**: Paste the output of every `Verify:` command (or screenshot path) into the commit/PR body. Never weaken an AC — mark `Blocked`, log why, and stop or pick the next unblocked ticket.
11. **Permanent IDs & scope discipline**: Never renumber/reuse IDs (`Dropped` keeps its file + reason). Discovered work becomes a new `Todo` ticket — never widen the active ticket.
12. **OSS preflight**: Run `bash scripts/preflight.sh` before the first commit and before any push (blocks on secrets, flags >1 MB binaries, checks vendored third-party licenses in `THIRD_PARTY_NOTICES.md` before choosing `LICENSE`).
13. **Never overwrite existing files**: Copy static GitHub templates from `assets/` without clobbering; diff and propose merges if a file exists.

## 5. Execution Loop (`next` mode)

1. Run `python3 scripts/backlog.py next` and `git log -5`.
2. Read the ticket + `AGENTS.md` (project facts & commands only).
3. Set `status: In Progress` in the ticket frontmatter.
4. Implement **strictly** what is in scope (update `ARCHITECTURE.md` in the same commit if a documented decision changes).
5. Run every `Verify:` check and capture evidence.
6. Set `status: Done`, run `python3 scripts/backlog.py lint && python3 scripts/backlog.py render`, and commit (`feat(E1-01): ...`).

## Bundled Resources

- [references/templates.md](./references/templates.md) — PRD, ARCHITECTURE, ROADMAP, and `AGENTS.md` skeletons with length budgets.
- [references/tickets.md](./references/tickets.md) — Canonical ticket format, vertical-slice good/bad examples, sizing & splitting rules.
- [references/execution-and-oss.md](./references/execution-and-oss.md) — Brownfield Step 0 inventory, DoD, Blocked/Change protocols, OSS checklist & GitHub sync.
- `scripts/backlog.py` — `lint`, `render` (`EPICS.md`), and `next` (DAG-aware).
- `scripts/preflight.sh` — Pre-commit/pre-push secret, large-file, and vendor-license check.
- `scripts/gh_sync.py` — Idempotent one-way GitHub Issues/Milestones sync (`--dry-run` default).
- `assets/` — Copy-verbatim `.github/` YAML issue forms, PR template, `SECURITY.md`, `CHANGELOG.md`, and pinned CI starter.
