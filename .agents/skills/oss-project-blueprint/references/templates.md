# Document Templates & Length Budgets

Delete any section that has nothing real in it. Never pad with generic boilerplate.

## `README.md` (≤ 120 lines)
- Title + 1-sentence pitch
- Hero screenshot / visual preview (if available, stored in `docs/media/`)
- Quickstart (≤ 5 commands to build & run)
- Links to `docs/PRD.md`, `docs/ARCHITECTURE.md`, `docs/ROADMAP.md`, `CONTRIBUTING.md`, `LICENSE`
- **Do NOT duplicate** feature lists, architecture diagrams, or full roadmaps inside `README.md`.

## `docs/PRD.md` (≤ 150 lines)
```markdown
# Product Requirements — <Project Name>

## Vision & Problem (≤ 5 lines)
## Non-Goals & Anti-Goals
- Explicit things this project will NOT build.

## Functional Requirements (Active Milestone: v0.1.0)
- **FR-001**: <Testable requirement>
- **FR-002**: <Testable requirement>

## Success Criteria
- **SC-001**: <Observable, measurable outcome>

## Open Assumptions & Clarifications
- [NEEDS CLARIFICATION: <specific question + options>]
- Assumption: <stated assumption to sign off at approval gate>
```
> Gate: Zero `[NEEDS CLARIFICATION]` markers may remain before generating tickets.

## `docs/ARCHITECTURE.md` (≤ 150 lines)
```markdown
# Architecture — <Project Name>

## System Overview
(Add a Mermaid diagram only once ≥ 2 real components exist.)

## Module Boundaries & Directory Layout
- `src/...` — responsibility

## Decided Technical Choices (ADRs)
Only record decisions ALREADY made. Format:
- **ADR-001 — <Decision>**: Chose X over Y because Z. Trade-off: W.

## Simplicity Gate & Constraints
- Hard platform/hardware constraints (e.g., dual-screen 1920×1080 + 1240×1080, offline-first).
- No abstraction layers without ≥ 2 concrete callers.

## Open Questions
- Undecided choices deferred until their ticket runs.
```

## `docs/ROADMAP.md` (≤ 60 lines)
```markdown
# Roadmap

## v0.1.0 — MVP (Detailed in `docs/backlog/`)
- **E0**: Brownfield hygiene & repo init *(only if existing files)*
- **E1**: Walking skeleton (runs end-to-end on real target)
- **E2**: <Core user journey #1>

## v0.2.0 — Polish (High-level only — no tickets yet)
- <One-line epic>

## v1.0.0 — Public Release (High-level only)
- <One-line epic>
```

## `AGENTS.md` (Project Facts Only — ≤ 60 lines)
Keep workflow rules in `SKILL.md`, NOT in `AGENTS.md`. Put only:
- Exact build, test, lint, and deploy commands
- Hard project/hardware constraints & non-negotiables
- One-line pointer: `Backlog workflow: see .agents/skills/oss-project-blueprint/SKILL.md and docs/backlog/EPICS.md.`
- Also create a 1-line `CLAUDE.md` containing `@AGENTS.md` for cross-agent compatibility.
