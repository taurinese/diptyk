# Brownfield Inventory, Execution Protocols & OSS Hygiene

## 1. Step 0 — Brownfield Inventory (`inventory` mode)
Before writing docs or running `git init` on a non-empty folder, list every top-level path and classify it with the user:

| Path | Action | Notes |
| :--- | :--- | :--- |
| `src/` / `app/` | **Keep / Promote** | Production code |
| `prototype/` | **Reference-only** | Add `prototype/README.md` marking it non-production, or archive |
| `blender/` / large PNGs (>1 MB) | **Hero media / LFS / Ignore** | Pick 1–2 hero images for `docs/media/`; ignore or LFS the rest |
| Vendored 3rd-party scripts | **Audit license** | Record in `THIRD_PARTY_NOTICES.md` and check compatibility before choosing `LICENSE` |
| Local IPs / ADB / tokens | **Strip / Ignore** | Must pass `scripts/preflight.sh` before the first commit |

Turn cleanup actions into an `E0` epic (e.g. `E0-01 Clean repo hygiene & git init`).

## 2. Execution Protocols (`next` mode)
- **Definition of Done**:
  1. All Acceptance Criteria pass and `Verify:` outputs (or screenshot paths) are included in the commit/PR body.
  2. `python3 scripts/backlog.py lint` passes with 0 errors.
  3. If code changes a documented decision, `docs/ARCHITECTURE.md` is updated in the same commit.
  4. Commit uses Conventional Commits referencing the ticket ID: `feat(E1-01): ...` (and `Closes #N` once synced to GitHub).
- **Blocked Protocol**: Never weaken an AC to finish a ticket. Set `status: Blocked`, append `- YYYY-MM-DD Blocked: <reason>, needs <action>` to `## Log`, inform the user, and optionally move to the next unblocked ticket.
- **Discovered Work**: If you uncover a bug or needed refactor outside the active ticket's scope, create a new `Todo` ticket (next free ID) and do NOT widen the current ticket.
- **Scope Change (Post-v0.1)**: Amend `docs/PRD.md` first, then add new tickets or mark retired tickets `status: Dropped` with a reason in `## Log`. Never reuse or renumber IDs.
- **Resume Procedure**: On a fresh session, run `python3 scripts/backlog.py next` and `git log -5`. Do not re-read the whole `docs/` directory.

## 3. Open-Source GitHub Hygiene Checklist
Copy static templates from `assets/` without overwriting existing files:
- `LICENSE` (confirm author name via `git config user.name` or ask — never invent)
- `THIRD_PARTY_NOTICES.md` (if any vendored code/assets exist)
- `SECURITY.md` (use GitHub Private Vulnerability Reporting, not a guessed personal email)
- `CHANGELOG.md` (Keep a Changelog + SemVer; `0.x` = unstable)
- `CONTRIBUTING.md` (dev setup, how to pick a ticket, Conventional Commits)
- `.gitignore` + `.gitattributes` (`* text=auto eol=lf` for WSL/Windows hygiene)
- `.github/ISSUE_TEMPLATE/{bug_report.yml,feature_request.yml,config.yml}`
- `.github/PULL_REQUEST_TEMPLATE.md`
- `.github/workflows/ci.yml` (least-privilege `permissions: { contents: read }`, pinned actions)
- Optional (`Large` tier): `CODE_OF_CONDUCT.md`, `.github/dependabot.yml`.

## 4. GitHub Issues Sync (`sync` mode)
1. Always run `python3 scripts/gh_sync.py --dry-run` first and show the exact plan to the user.
2. Obtain explicit confirmation before running `python3 scripts/gh_sync.py --apply`.
3. `gh_sync.py` is **one-way and idempotent** (matches `[E1-01]` prefix in existing issue titles to avoid duplicates) and writes `issue: #N` back into ticket frontmatter.
4. Label 2–3 dependency-free `P2` tickets as `good first issue` for contributor onboarding.
5. After sync, GitHub Issues become the live source of truth for status.
