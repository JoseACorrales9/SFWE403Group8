# October 28, 2026 assigned-task handoff

This is a reviewable local correction package against the source files supplied through the SFWE403Group8 Drive folder. No Google Drive, GitHub or Jira content was modified. “Main branch” is the user's description of this snapshot; a Git commit SHA was not independently verified.

| Task | Delivered change | Remaining decision/acceptance |
|---|---|---|
| SXFT8-31 | Graduate admissions scope proposal, exact conflicting sections and proposed corrections | Team/instructor approval remains pending; preserve legitimate funding questions |
| SXFT8-36 | Versioned JSON fixture, opt-in demo importer, 16 accounts/5 programs/7 application snapshots/3 evaluator assignments/1 active student | Review representative coverage; fixture states do not complete lifecycle workflows |
| SXFT8-37 | All 50 section 9 requirements mapped, detailed 9.1.7 criteria, executable/manual test IDs and visible gaps | Compare with full Jira acceptance criteria if available |
| SXFT8-16 | Complete program-creation field set, assigned-advisor permissions, campus/term pairs, validation, migration and acceptance tests | Team review and remaining platform checks in TEST_RESULTS.md |

## Source files to review

- `src/main/java/edu/arizona/gdas/ProgramService.java`: program validation/persistence and advisor permission rules.
- `ApiController.java`: program/access endpoints and applicant offering selection.
- `AdmissionsService.java`: null-safe required-field handling.
- `SeedData.java`: bootstrap ordering and compatibility offering rows.
- `EmulatedDataSeeder.java`: opt-in transactional dataset import.
- `src/main/resources/static/app.js` and `style.css`: complete creation/edit form, offerings, catalog display and advisor permission management.
- `src/main/resources/db/migration/`: original schema baseline and additive migration; `pom.xml` adds Boot-managed Flyway.
- `application.properties`, `application-demo.properties`, `emulation/university-data.json`: migration configuration, isolated demo profile and synthetic records.
- `src/test/java/edu/arizona/gdas/`: original regression tests plus program, fixture and migration coverage.
- `scripts/browser-acceptance.cjs` and `http-restart-check.py`: optional reproducible browser and process-restart tests.

## Applying the package

Use a local branch or separate working copy. The ZIP includes the corrected source tree and a unified patch. From the root of your matching source checkout, run `git apply --check` on the patch before `git apply`; stop and review if the check fails, because your checkout may have changed. The patch includes only new/changed files and does not replace your .git or data/ directories. Alternatively, compare the included source tree and copy only the listed changed files. Read DATABASE_UPGRADE.md before starting against an existing v0.1 database.

Keep `schema.sql` as the frozen v0.1 reference; do not manually apply it together with Flyway. The package omits data/, credentials, node_modules/, .git/ and compiled target/ output. Build the JAR locally with Java 17+ and Maven 3.6.3+.

## Review order

Read SXFT8-31-SCOPE-DECISION.md, then SXFT8-16-ACCEPTANCE.md. Run `mvn clean verify`, optionally run `python3 scripts/http-restart-check.py --with-browser`, and perform the remaining team/platform checks. Use SXFT8-36-EMULATED-DATA.md for demo accounts and SXFT8-37-TRACEABILITY.md for requirement-by-requirement evidence.

Do not mark the whole system done: submission, documents, reviewer portals, final decisions, acceptance letters, analytics and real integrations remain incomplete. The existing project notes document those limits, and this handoff retains them explicitly.
