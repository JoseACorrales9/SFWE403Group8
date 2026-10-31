# SXFT8-37: requirements-to-test traceability

Source: supplied UA-GDAS System ConOps and Requirements, version 1.0, September 1, 2026. This matrix inventories every numbered software requirement in section 9 and decomposes the assigned creation GUI into field-level criteria. Issue titles are from the supplied October 28 screenshot; complete Jira acceptance criteria were not supplied.

“Verified increment” means the named behavior has executable evidence within the stated limits. “Partial” does not mean the entire requirement passed. Planned tests have not been executed. Raw counts, environment, browser limitations and restart evidence are recorded in TEST_RESULTS.md and docs/verification/. No test coverage percentage or official Jira completion is claimed.

## Four assigned tasks

| Jira | Evidence | Closure condition |
|---|---|---|
| SXFT8-31 | SXFT8-31-SCOPE-DECISION.md, exact source sections and proposed dispositions | Team/instructor scope decision still pending |
| SXFT8-36 | JSON fixture, demo importer, EmulatedDataTests and default-profile test | Fixture ready for review; does not implement snapshot workflows |
| SXFT8-37 | This inventory, criteria and test-ID mapping; TEST_RESULTS.md | Review against any additional Jira acceptance criteria |
| SXFT8-16 | ProgramService, ApiController, browser form, migrations, ProgramTests, browser/HTTP tests | Review code and execute outstanding team/platform acceptance checks |

## Section 9 inventory

| Requirement | Title | Status | Evidence / planned test | Scope of evidence or gap |
|---|---|---|---|---|
| 9.1.1 | Create Account | Partial | AdmissionsTests.registrationIsPendingAndHashesSecrets | Required fields, pending approval and hashes checked; complete Jira/field-validation review remains. |
| 9.1.2 | User Login | Verified increment | AdmissionsTests.fifthFailureLocksEvenCorrectPassword; successfulLoginClearsFailures; realLoginAndApprovalWorkflow | Five-attempt lockout, approval and real session authentication checked. |
| 9.1.3 | Change Password | Partial | AdmissionsTests.recoveryNeedsBothAnswers | Both answers required; global session invalidation after reset is still absent. |
| 9.1.4 | Update User Information | Partial | ProgramTests.demotingAdvisorClearsDelegatedPermissions; UI-05 | User maintenance exists; not every account-field criterion is tested. |
| 9.1.5 | Student Application GUI | Partial | AdmissionsTests.ownerIsolationAndDraftPersistence; PG-10; UI-06 | Draft form/ownership and selected offering only; structured documents, payment and final submission remain. |
| 9.1.6 | Modify Student Application | Partial; scope wording proposed | AdmissionsTests.ownerIsolationAndDraftPersistence | Draft edit/ownership verified; submitted editing and final/deferral policy remain unresolved. |
| 9.1.7 | Create New Degree Program Application GUI | Verified increment | PG-01 through PG-12; UI-01 through UI-07; HTTP-01 | All listed program-template field groups covered; see detailed criteria below. Subject to supplied-title-only Jira review. |
| 9.1.8 | Modify Existing Degree Program GUI | Partial | PG-04, PG-11; UI-02 | Existing fields/offerings editable with assignments; historical application requirement versioning remains. |
| 9.1.9 | Application Reviewer GUI | Not implemented | Planned R-01: assigned reviewer sees applications and internal comments; applicant cannot | Reviewer role/fixture rows do not implement a portal. |
| 9.1.10 | View Graduate Degrees GUI | Verified increment | PG-01; UI-01, UI-02 | Catalog displays stored program fields/offerings; browser coverage is limited to recorded environments. |
| 9.1.11 | Filter Specified Scholarships for Viewing GUI | Not implemented; scope wording proposed | Planned F-01: every documented filter and role-limited result | No complete filtered-application view. |
| 9.1.12 | Generate Reports GUI | Not implemented | Planned REP-01: compare GUI/CSV reports across term/status/decision/campus | No reporting/export endpoint. |
| 9.1.13 | Upload Letter of Recommendation | Not implemented | Planned REF-01: redeem valid invitation once and submit text/DOCX/PDF | Token issuance is only an initial increment. |
| 9.2.1 | Store User Account Information | Verified increment | AdmissionsTests.registrationIsPendingAndHashesSecrets; realLoginAndApprovalWorkflow | Persistence/public projection checked; credentials stored as hashes. |
| 9.2.2 | Manage User Accounts | Partial | PG-05, PG-06, PG-12 | Admin maintenance only; authorized IT management and full validation remain. |
| 9.2.3 | Store Graduate Program Application | Partial | AdmissionsTests.ownerIsolationAndDraftPersistence; PG-10; DB-01 | JSON drafts and campus/term persist; full structured application/document model remains. |
| 9.2.4 | Store Graduate Degree Program Information | Verified increment | PG-01, PG-02, PG-08; DB-01; HTTP-01 | Program fields and offering pairs persist across actual restart; migration preserves v0.1 data. |
| 9.2.5 | Retrieve / Manage a Graduate Degree Program Requirements | Partial | PG-04, PG-11; UI-02 | Admin/assigned-advisor program maintenance; requirements versioning remains. |
| 9.2.6 | Retrieve Graduate Degree Applications | Partial | AdmissionsTests.ownerIsolationAndDraftPersistence | Admin/owner listing exists; advisor/reviewer application access is not implemented. |
| 9.2.7 | Filter Student Applicants | Not implemented | Planned F-01 | No arbitrary-field application filtering. |
| 9.2.8 | Store Letter of Recommendation | Not implemented | Planned REF-01 | No recommendation content/file storage. |
| 9.3.1 | Review Applications | Not implemented | Planned R-01 | Emulated reviewer assignments are fixtures only. |
| 9.3.2 | Enter Final Review Recommendation | Not implemented | Planned R-02: assigned reviewer records valid recommendation | Seeded decisions do not prove a decision workflow. |
| 9.3.3 | Send Notification to Graduate Degree Advisor | Not implemented | Planned R-03: final review notifies assigned advisor | No review-completion notification. |
| 9.4.1 | Retrieve/Update Application for a Prospective Student | Partial | AdmissionsTests.ownerIsolationAndDraftPersistence | Own draft retrieval/update; submitted/final decision policy incomplete. |
| 9.4.2 | Prepare Application for Review | Not implemented | Planned AP-01: complete and incomplete applications, document/payment/reference checks | No final submission/readiness validator. |
| 9.4.3 | Application Communication with Applicant | Partial | AdmissionsTests.ownerIsolationAndDraftPersistence | Random invitation hashing/expiry checked; redemption and actual or complete simulated communications remain. |
| 9.4.4 | Application Communication with Reviewer(s) | Not implemented | Planned AP-02: reviewer assignment and notifications | No review invitation processor. |
| 9.4.5 | Application Status Notification to Graduate College | Not implemented | Planned AP-03: complete review triggers Graduate College status | No completed-review notification workflow. |
| 9.4.6 | Monitor Review Committee Status | Not implemented | Planned AP-04: committee status and reminders | No committee monitoring/reminders. |
| 9.5.1 | Formally Create Graduate Degree Program | Partial | PG-01, PG-04; UI-01 | Program template fields exist; resident/nonresident tuition per credit is not the application fee and is not implemented. |
| 9.5.2 | Send Formal Application Status to Applicant | Not implemented | Planned ADM-01: official decision letter and simulated email/print delivery | No acceptance/rejection letter generation. |
| 9.5.3 | Process Applicant Acceptance Into a Degree Program | Not implemented | Planned ADM-02: acceptance into a specified program | Active-student fixture is not an acceptance processor. |
| 9.5.4 | Notify Registrar of Applicant Intent to Matriculate | Not implemented; integration emulated | Planned ADM-03: intent-to-matriculate triggers emulated registrar notification | No real registrar integration is required for course scope. |
| 9.5.5 | Create Accepted Student Account | Not implemented; fixture available | EmulatedDataTests.fixturesCoverRolesStatesOfferingsAndUniversityDataSources; planned ADM-04 | One emulated active-student record exists; creating accounts from accepted applications is not implemented. |
| 9.6.1 | Generate Current Graduate Application Report | Not implemented | Planned REP-01 | No full current-applications report. |
| 9.6.2 | Create Tailored Graduate Application Report | Not implemented | Planned REP-02: user-selected fields and matching CSV | No tailored report. |
| 9.6.3 | Accepted / Approved Application Report | Not implemented | Planned REP-03: accepted/recommended/matriculating fixture selection | No accepted report. |
| 9.6.4 | Denied or Deferred Application Report | Not implemented | Planned REP-04: denied/deferred fixture selection | No denied/deferred report. |
| 9.6.5 | Pending / In Review Application Report | Not implemented | Planned REP-05: pending/in-review fixture selection | No in-review report. |
| 9.6.6 | Generate a Graphical Analysis Report | Not implemented | Planned REP-06: chart aggregates match fixture records | No analytics charts. |
| 9.7.1 | Integration | Partial | UI-07; HTTP-01 | One Linux Chromium browser and desktop/mobile viewport checks; Windows/macOS execution, Safari/Firefox and physical devices remain. |
| 9.7.2 | Scalability | Not verified | Planned NFR-01: agree load/concurrency targets, then measure | No user-load or scaling evidence. |
| 9.7.3 | Security and Compliance | Partial | AdmissionsTests.anonymousAndCsrfRequestsDenied; PG-03 through PG-07 | Session/CSRF/permissions checked; broader security assessment remains. |
| 9.7.4 | Data Privacy Protections | Not verified as compliance | EmulatedDataTests.demoAccountsAreSyntheticHashedAndIncludeNegativeCases | Synthetic data and hashed credentials are not a privacy/FERPA certification. |
| 9.7.5 | Username and Password | Verified increment | AdmissionsTests.realLoginAndApprovalWorkflow; anonymousAndCsrfRequestsDenied | Authenticated records require credentials; public registration/recovery/CSRF pages remain accessible. |
| 9.7.6 | Account Creation | Partial | AdmissionsTests.registrationIsPendingAndHashesSecrets; realLoginAndApprovalWorkflow | Approval enforced; NetID is optional in 9.1.1 but implied mandatory here—requirements decision needed. |
| 9.7.7 | Unauthorized Users | Verified increment | AdmissionsTests.anonymousAndCsrfRequestsDenied; disabledSessionCannotReadRecords; PG-07 | Unauthorized/disabled API requests fail; not a complete penetration test. |
| 9.7.8 | Granted Permissions | Partial | AdmissionsTests.applicantCannotManageUsersOrPrograms; ownerIsolationAndDraftPersistence; PG-03 through PG-07, PG-12 | Program authorization added; other future roles/workflows remain. |
| 9.7.9 | User Support | Partial | README.md; SXFT8-16-ACCEPTANCE.md; SXFT8-36-EMULATED-DATA.md | Setup and task-specific guidance; comprehensive end-user help is not implemented. |

## Section 9.1.7 criteria

PG identifiers resolve to exact executable JUnit methods in SXFT8-16-ACCEPTANCE.md. PG-02 is a parameterized invalid-request test, not a UI-only assertion.

| Criterion | UI/API field | Verification |
|---|---|---|
| Authorized Graduate College administrator | ADMIN account and server check | PG-01, PG-07; UI-01 |
| Specific degree program advisors | Delegated colleges; assignments on creation | PG-03–PG-06, PG-12; UI-04, UI-05 |
| Graduate degree name | name | PG-01, PG-02; UI-01 |
| Masters / Doctorate level | level enum | PG-01, PG-02; UI-01 |
| Graduate degree college | college | PG-01, PG-02, PG-04; UI-04 |
| Graduate degree description | description | PG-01, PG-02; UI-01 |
| Campus offered | offerings[].campus | PG-01, PG-02, PG-08, PG-10; UI-01, UI-06 |
| Term offered | offerings[].term | PG-01, PG-02, PG-10; UI-01, UI-06 |
| Degree requirements | requirements | PG-01, PG-02; UI-01 |
| Application deadline | deadline | PG-01, PG-02, PG-09; HTTP-01 |
| Application fee amount | fee, exact cents including zero | PG-01, PG-02, PG-09; UI-01, UI-03 |
| Tailored supplemental questions | questions, editable examples for sponsor, TA/RA, funding and international English test details | PG-01, PG-02; UI-01 |
| Other specific requirements | other_requirements, optional free text | PG-01, PG-02, PG-08; UI-01, UI-02 |
| Program contact information | contact, free text | PG-01, PG-02; UI-01 |
| Storage support in 9.2.4 | programs and program_offerings | PG-01; DB-01–DB-02; HTTP-01 |
| Browser error/cancel behavior | form validation, server messages, Cancel | UI-03 |

The 12 data groups are name, level, college, description, campus, term, requirements, deadline, fee, supplemental questions, other requirements and contact. Multiple campus/term pairs and exact authorization policy also address gaps identified by the existing SPRINT_STATUS.md; they are documented implementation choices.

## Supporting system requirements and scope conflicts

| Source | Mapping / disposition |
|---|---|
| 2–5, 7.5, 8.1 | Scope decision plus emulated applicant/evaluator/accepted-student data sources |
| 8.1.1–8.1.1.2, 8.1.2.2, 8.3.1, 8.4.2–8.4.3, 8.5.1–8.5.3, 8.5.6, 8.6.1–8.6.2 | Explicit proposed errata/deferments in SXFT8-31-SCOPE-DECISION.md; approval pending |
| 8.2 | Role-aware program UI; comprehensive role portals remain partial |
| 8.3 / 8.3.2 | Document uploads remain unimplemented |
| 8.4–8.6 | Full communication/review/acceptance workflows remain unimplemented; fixture snapshots are not passing evidence |
| 8.7 | Reporting remains unimplemented |
| 8.8–8.13 | Broad security, roles, integration, scalability, training and interfaces are represented by corresponding section 9 rows; quantitative acceptance targets and complete verification remain |

## Evidence maintenance

For each future implementation change, update the requirement row, add the exact test method or manual procedure, record the result/environment/date, and link any defect to its requirement. Do not replace planned results with PASS because a fixture contains the desired final state. Resolve SXFT8-31/SXFT8-32 wording with the requirements owner before changing the approved baseline.
