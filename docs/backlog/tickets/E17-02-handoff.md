---
id: E17-02
epic: E17
epic_title: Distribution readiness
milestone: v1.0.0
priority: P0
size: M
type: chore
status: Done
issue: #89
depends_on: []
implements: [FR-009]
---

# E17-02 — Document development setup, controls, migration and outstanding validation

## Files
README.md, CHANGELOG.md, docs/PRD.md, docs/ARCHITECTURE.md, docs/ROADMAP.md

## Interfaces
Document the unreleased feature set, hardware gates and signature migration. Link the release procedure and remove unsupported performance claims.

## Acceptance Criteria
- [x] Document the unreleased feature set, hardware gates and signature migration. Link the release procedure and remove unsupported performance claims. Verify: `python3 .agents/skills/oss-project-blueprint/scripts/backlog.py lint` → no errors.

## Not in scope
Version change, new tag, production signing or publication.
