---
id: E17-01
epic: E17
epic_title: Distribution readiness
milestone: v1.0.0
priority: P0
size: M
type: feature
status: Done
issue: #82
depends_on: []
implements: [FR-009]
---

# E17-01 — Require verified release signing and stage drafts only

## Files
app/build.gradle.kts, .github/workflows/release.yml, tools/release/release_guard.py, tools/release/test_release_config_and_guard.py, ReleaseConfigGuardTest.kt, docs/RELEASE.md

## Interfaces
Fail closed without external signing. Require a reviewed main tag, unit tests, signed non-debug APK, pinned certificate, matching package and version, checksum and manual draft-only distribution.

## Acceptance Criteria
- [x] Fail closed without external signing. Require a reviewed main tag, unit tests, signed non-debug APK, pinned certificate, matching package and version, checksum and manual draft-only distribution. Verify: `./gradlew testDebugUnitTest --tests '*ReleaseConfigGuard*'` → BUILD SUCCESSFUL.

## Not in scope
Creating keys, pushing a tag, signing or publishing a production release.
