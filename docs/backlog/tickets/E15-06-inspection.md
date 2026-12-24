---
id: E15-06
epic: E15
epic_title: Studio and artwork
milestone: v0.8.0
priority: P0
size: M
type: feature
status: Done
issue: #94
depends_on: []
implements: [FR-003]
---

# E15-06 — Read local game details during case inspection

## Files
BottomShelfView.kt, MainActivity.kt, InspectionDetails.kt, values/launcher_strings.xml, values-fr/launcher_strings.xml, InspectionDetailsTest.kt, README.md

## Interfaces
Expose game details via X and touch during inspection in either screen assignment. Show only local fields, support scrolling and dismissal, preserve selection and favorites, and provide a localized fallback for missing metadata.

## Acceptance Criteria
- [x] Expose game details via X and touch during inspection in either screen assignment. Show only local fields, support scrolling and dismissal, preserve selection and favorites, and provide a localized fallback for missing metadata. Verify: `./gradlew testDebugUnitTest --tests '*InspectionDetails*'` → BUILD SUCCESSFUL.

## Not in scope
Remote scraping and additional case textures.
