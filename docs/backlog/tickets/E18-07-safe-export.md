---
id: E18-07
epic: E18
epic_title: In-game companion
milestone: v1.1.0
priority: P0
size: M
type: feature
status: Done
issue: 139
depends_on: [E18-01]
implements: [FR-009, FR-010]
---

# E18-07 — Protect existing settings exports and explain migration limits

## Context
Android may return an existing document from ACTION_CREATE_DOCUMENT. Opening a truncating stream before checking it risks losing a good backup even when a write eventually fails. A cache copy cannot make an external provider write atomic.

## Files
BackupDocuments.kt, English and French launcher strings, backup wiring and notification tests, docs/RELEASE.md.

## Interfaces
- Consumes: the document URI returned by CreateDocument, the version 1 settings export and the private journal policy.
- Produces: a new settings document only when the target can be verified empty. Suggest a distinct filename and tell users to select a new file if the destination has content or cannot be checked.

## Acceptance Criteria
- [x] Validate settings before opening any output. Off the UI thread, check the selected document using a bounded read. Reject a nonempty or unverifiable target without ever opening the write stream. Confirm the original bytes are unchanged. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.
- [x] A new empty document exports and round-trips. Partial writes, flush or close failures must never report success. Preserve skipped-game counts. Provide English and French feedback on destination refusal, plus a migration reminder that notes and custom artwork links stay local. Verify: `./gradlew testDebugUnitTest --tests '*Backup*'` → BUILD SUCCESSFUL.
- [x] Explain in the migration checklist how to preserve private notes before changing installations, manually reassign images and recover recent games from restored timestamps after scan. Explicitly document that provider writes are not atomic. Verify: `grep -iE 'journal|artwork|timestamp|atomic' docs/RELEASE.md` → all four terms present.
- [x] Preserve the full build and existing tests. Verify: `./gradlew testDebugUnitTest assembleDebug lintDebug` → BUILD SUCCESSFUL.

## Not in scope
Exporting notes or media, deleting provider files, guarantees against concurrent modification, provider-specific rename or uninstalling the app.
