# SXFT8-16: create a new degree program application GUI

Baseline: ConOps 9.1.7, page 19; related storage 9.2.4, page 23; access controls 9.7.6–9.7.8, page 33. Full Jira descriptions/acceptance criteria were not available; these checks derive from the supplied requirements.

## Implemented behavior

Administrators may create degree programs. Advisors may create only within explicitly delegated colleges. On creation the advisor receives an edit assignment for that new program. Administrators may grant/revoke colleges and existing program assignments in Users → Manage user → Advisor program permissions. Setting a different role clears advisor grants. Unassigned advisors and all other roles cannot create programs, even by calling the API directly.

The form includes name, Masters/Doctorate level, college, description, campus/term offerings, degree requirements, deadline, application fee, tailored supplemental questions, other specific requirements, and contact information. The five example supplemental prompts are prefilled for new programs and editable. Optional supplemental/other fields may be blank. Program IDs are assigned by the server and are no longer editable form inputs.

Required text is trimmed and bounded; offerings must use Main, Online or Distance, have a nonblank term, and be unique (1–24 pairs). Fees accept zero and exact cents up to the existing DECIMAL(10,2) limit. Invalid requests write no program or offering rows. Past deadlines can be saved for closed/historical templates; applicants cannot start an application after the deadline. One fee/deadline applies to all offerings in this increment. Contact is free text to allow a name, email and/or phone.

The browser shows stored offerings and all requirement fields in the catalog. Starting an application requires selecting a valid campus/term pair. Existing single-offering API clients remain compatible. An offering already selected by an application cannot be removed through program editing.

## Automated test cases

| ID | Test / expected result |
|---|---|
| PG-01 | ProgramTests.administratorCreatesAllFieldsAndOfferings: all 12 field groups persist, including exact $90.50 fee and two offering rows. |
| PG-02 | ProgramTests.invalidProgramDoesNotWriteAnyRecords: 23 invalid field/offerings variants return 400 with no partial records. |
| PG-03 | ProgramTests.roleAloneDoesNotPermitCreation: APPLICANT, REVIEWER, IT, REFERENCE and unassigned ADVISOR each receive 403. |
| PG-04 | ProgramTests.advisorCanCreateOnlyInDelegatedCollegeAndEditAssignedPrograms: scoped creation/own-program editing succeeds; other colleges/programs fail. |
| PG-05 | ProgramTests.onlyAdminCanGrantAndRevocationTakesEffectImmediately: only admin may assign; revocation affects subsequent requests. |
| PG-06 | ProgramTests.invalidGrantPreservesPreviousPermissions: invalid target IDs leave existing grants intact. |
| PG-07 | ProgramTests.disabledAdvisorAndMissingCsrfAreDenied: disabled account, missing CSRF and anonymous access fail. |
| PG-08 | ProgramTests.legacySingleOfferingRemainsCompatible: old request shape remains usable. |
| PG-09 | ProgramTests.zeroFeeOptionalFieldsAndHistoricalDeadlineAreAllowed: zero/blank optionals save; closed application creation fails. |
| PG-10 | ProgramTests.applicationMustSelectAnOfferedPair: mismatched/omitted pair fails; valid pair persists. |
| PG-11 | ProgramTests.editingCannotRemoveAnOfferingUsedByAnApplication: failed update preserves prior program/offerings. |
| PG-12 | ProgramTests.demotingAdvisorClearsDelegatedPermissions: role change removes grants. |
| DB-01 | MigrationTests.originalDatabaseKeepsRecordsAndBackfillsOfferings: v0.1 records/credentials/drafts survive migration. |
| DB-02 | MigrationTests.freshDatabaseMigratesAndSecondRunIsIdempotent: fresh schema and rerun verified. |
| DB-03 | MigrationTests.nonemptyDatabaseRequiresExplicitBaselineConsent: unrelated nonempty databases are not automatically adopted. |

## Browser acceptance steps

Run the demo profile using the instructions in SXFT8-36-EMULATED-DATA.md. Use a throwaway local copy for these checks.

1. Sign in as admin; open Add program. Check all labels, five initial supplemental prompts, keyboard focus and narrow-window layout.
2. Try a blank name, blank description, blank term, negative fee and a fee with three decimals. Expect native validation to prevent submission; direct API equivalents must return 400.
3. Create a program with Main/Fall 2030 and Online/Spring 2031, fee 90.50, supplemental questions and other-specific-requirements text. Expect a program ID and all fields in the catalog.
4. Edit/reopen the program, then stop/restart the server. Expect all saved values and offering pairs unchanged.
5. Sign in as demo_advisor. Create an Engineering program. Verify Science creation and editing an unassigned program are denied by the server.
6. Sign in as demo_unassigned or demo_draft. Verify Add program/Edit program controls are absent and direct creation is denied.
7. As admin, revoke an advisor's college and program assignments. Verify the advisor loses those permissions on the next request. Restore grants through the same form if desired.
8. As demo_draft, select Online/Spring 2031 for the new program and create a draft. Verify the saved application retains that pair.
9. Create a duplicate campus/term row. Expect an understandable error and no new program. Remove the duplicate and retry successfully.
10. Press Cancel on a partially completed form. Expect no saved record. Enter text containing angle brackets/quotes and verify it displays as text, not executable markup.

Browser automation and restart results, including any unexecuted checks, are recorded in TEST_RESULTS.md. Separate acceptance remains for Safari/Firefox, assistive technology, team machines and any Jira criteria absent from the source material.
