# Contributing to dip/tyk

Thank you for your interest in contributing to **dip/tyk**!

## Dev Setup
1. Install JDK 17+ and Android SDK (API 34+).
2. Clone the repository and build:
   ```bash
   ./gradlew assembleDebug
   ```
3. Run unit tests and backlog lint:
   ```bash
   ./gradlew testDebugUnitTest
   python3 .agents/skills/oss-project-blueprint/scripts/backlog.py lint
   ```

## Picking Work
- Check [docs/backlog/EPICS.md](./docs/backlog/EPICS.md) or GitHub Issues (look for `good first issue`).
- Keep PRs scoped to **one ticket** (vertical slice).
- Include the output of every ticket `Verify:` command (or a device screenshot) in your PR description.

## Commit Convention
Use [Conventional Commits](https://www.conventionalcommits.org/) referencing the ticket ID:
- `feat(E1-01): attach dual-display presentation on AYN Thor`
- `fix(E2-02): handle missing cover art gracefully`
- `docs(architecture): record bottom 3D engine choice`
