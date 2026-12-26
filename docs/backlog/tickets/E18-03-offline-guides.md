---
id: E18-03
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P1
size: M
type: feature
status: Todo
issue: 134
depends_on: [E18-02]
implements: [FR-010]
---

# E18-03 — Read and search a personal guide offline

## Files
Journal dialog, companion activity, guide reader and loader, guide tests.

## Interfaces
A local UTF-8 guide next to the game, named after the ROM stem with the suffix .guide.txt. Show it from the journal and companion, including games without a note. Read on a worker, without modifying source files.

## Acceptance Criteria
- [ ] Read French and English text with a 512 KiB limit. Search within the guide, advance and wrap between matches. Handle missing, invalid, oversized and inaccessible files gracefully. Cancel stale reads. Verify: `./gradlew testDebugUnitTest --tests '*Guide*' --tests '*Companion*'` → BUILD SUCCESSFUL.
- [ ] Preserve the rest of the app. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Bundled guides, executable markup and remote services.
