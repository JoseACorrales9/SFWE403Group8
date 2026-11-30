> November 29 UI update: the formerly missing input controls are now available. See [MINIMAL_INPUT_UI.md](MINIMAL_INPUT_UI.md). Earlier frontend limitations below describe the November 23 snapshot.

# UA-GDAS backend task tracker

Owner: **Jose — backend**. Frontend screens, layout, chart rendering, browser styling, and user-facing help pages are assigned outside this tracker.

Created: November 23, 2026 (America/Phoenix).
Updated for backend increment 1, delivered as a local ZIP. No GitHub or Jira mutations.
API and compatibility notes: [BACKEND_INCREMENT_1.md](BACKEND_INCREMENT_1.md).
Baseline: [SFWE403Group8/main](https://github.com/JoseACorrales9/SFWE403Group8/tree/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4), commit `b6d91924a63012d5341ed8bbc22a8fb57e91bfd4`.
Source: *UA-GDAS System ConOps and Requirements (1).pdf*, revision 1.0, and the accompanying requirements gap review.

## Tracking rules

- IDs BE-001–BE-040 are local tracking IDs, not existing Jira or GitHub issue numbers.
- **[x] Complete** means that the listed backend capability is implemented in the reviewed code. It does not mean the entire related frontend story or full requirement is accepted.
- **[ ] Partial** means some backend code exists and the described gap remains. **Missing** means no implementation was found. **Unverified** means evidence/configuration remains. **Decision needed** means implementation depends on a stated scope interpretation.
- Priorities P1 → P2 → P3 define suggested implementation order, not course release commitments. Review policy and data contracts first; tests/documentation continue with each increment.
- Original baseline status: **10 implemented; 12 partial; 13 missing; 3 unverified; 2 decision items.** These are task counts, not a percentage of requirements completed or effort remaining.
- Current evidence: [matching GitHub CI](https://github.com/JoseACorrales9/SFWE403Group8/actions/runs/41014055256) passed **50 Java tests**. The prior review reran **14 JavaScript tests**, all passed; those UI checks are frontend/shared evidence. No new code or tests were added when creating this tracker.
- Statuses are a snapshot of the reviewed commit. Update this document after verified changes; it is not automatically synchronized with GitHub or Jira.
- New features need server validation, authorization, persistence, appropriate error responses, and meaningful backend tests. Preserve confidential letters/review content on every new endpoint.

Current increment status: **14 complete; 11 partial; 10 missing; 3 unverified; 2 decision items.** These are backend tracker task counts, not overall project acceptance. BE-010/011 remain partial for the items described below. Verification is recorded in [BACKEND_TEST_RESULTS.md](BACKEND_TEST_RESULTS.md).

## Remaining backend work

| Task | Status | Priority | Backend deliverable / current gap | Requirements | Completion evidence |
|---|---|---|---|---|---|
| [ ] BE-003 | Partial | P1 | **Complete account-management API** — Admin edits exist; IT is limited to unlocks. Add authorized IT management and account removal/deactivation policy; support NetID updates and full server field validation. | 9.1.4; 9.2.2; 8.9 | An authorized account manager can perform allowed changes; other roles cannot. Preserve self-disable safeguards and audit/history references. |
| [ ] BE-005 | Partial | P1 | **Align role capabilities with requirements** — Enable scoped advisor program creation/application edits, authorized admin/advisor internal reviews, and scoped advisor reports. Resolve permissions with SCOPE-02. | 9.1.7; 9.1.9; 9.4.1; 8.7; 9.6.3–9.6.6 | Tests prove each newly allowed action and deny cross-program/cross-applicant access; update existing tests that assert the old restrictions. |
| [ ] BE-010 | Partial | P1 | **Structured application data contract advanced** — Added typed repeating education and reference contacts, conditional sponsor/experience/funding/international data, GPA-scale support, and compatibility with saved legacy text. Per-education transcript linkage and final frontend/team field acceptance remain. | 9.1.5; 9.2.3 | Round-trip and validation tests added; see BACKEND_INCREMENT_1.md. File categories are application-scoped; per-entry links remain. |
| [ ] BE-011 | Partial | P1 | **Submission validation advanced** — Added required personal/education/reference fields, conditional English/sponsor/experience/funding data, program questions, document categories, dates/numbers and field-level errors. Incomplete draft saves and pre-decision edits remain supported. Payment prerequisite/schema awaits SCOPE-04; per-education transcript linkage and team acceptance remain. | 9.1.5; 9.2.3; 9.4.2 | Valid/invalid, conditional, atomicity, scope and no-completed-letter-prerequisite tests added. Keep partial pending payment policy and remaining BE-010 links. |
| [ ] BE-013 | Missing | P1 | **Application fee/payment-information backend** — Persist fee amount/status/reference information needed for applications and reports. Course payment simulation is subject to SCOPE-04. | 9.1.5; 9.2.3; 9.6.1 | A backend test records and retrieves an agreed simulated payment outcome. Do not add a live payment provider without a requirement/decision. |
| [ ] BE-015 | Partial | P1 | **Lifecycle/state transitions and decision mapping** — Status and decision setters exist. Define allowed transitions and distinguish reviewer recommendation, department decision, formal admission, deferral, and applicant intent. | 9.3.2; 9.4.2–9.4.5; 9.5.2–9.5.3 | Apply SCOPE-02; reject invalid transitions and preserve audit evidence. Add Intent to Matriculate with BE-026, without permitting unauthorized decision writes. |
| [ ] BE-017 | Missing | P2 | **Private reviewer–advisor communication** — Add two-way staff comments/messages distinct from applicant-visible messages. | 9.3.3 | Only assigned/authorized staff can read/write; applicant and reference endpoints never return internal conversation content. |
| [ ] BE-021 | Missing | P2 | **Applicant communication email service** — Portal messages exist, but admin/advisor applicant emails do not. Add authorized delivery using existing mail capabilities with recorded outcomes. | 9.4.3; 8.4.1 | Mock recipient/content/failure cases and preserve portal history; avoid sending private review content to applicants. |
| [ ] BE-022 | Missing | P2 | **Review due dates and ready-for-review emails** — Store a review due date and notify assigned reviewers with links to assigned applications and the due date. | 9.4.4 | Correct recipients, links, due dates, and authorization are tested; no notification exposes unassigned applications. |
| [ ] BE-023 | Partial | P2 | **Outstanding-review reminder backend** — Progress query exists; add due-date queries and authorized reminder sending. | 9.4.6 | Completed reviews are excluded; approaching-deadline outstanding reviews are returned; duplicate/retry behavior is defined. Scheduled sending is optional unless required; a manual reminder endpoint can satisfy the stated action. |
| [ ] BE-024 | Missing | P2 | **Advisor decision submission and Graduate College notification** — Add an advisor program-decision workflow and email to authorized Graduate College recipients, separate from final College admission. | 9.4.5 | Persist decision/actor/time, enforce program scope, and test Recommend/Deny/Defer mapping under SCOPE-02. |
| [ ] BE-025 | Missing | P2 | **Formal decision letter generation and delivery** — Generate program-specific acceptance/rejection letters, deliver email, and expose an authorized printable artifact/download. | 9.5.2 | Email and printable content match the recorded decision; actor/recipient/delivery outcome are recorded. Frontend owns download/print controls; physical mailing is an administrative action. |
| [ ] BE-026 | Missing | P2 | **Applicant acceptance and Intent to Matriculate** — Record an admitted applicant's agreement through an authorized workflow and transition to Intent to Matriculate. | 9.5.3 | Deny intent for rejected/non-admitted applications; enforce ownership/staff authorization; make duplicate processing safe. |
| [ ] BE-027 | Missing | P2 | **Simulated Registrar notification** — Produce a persisted simulation event/output after official intent is recorded, identifying the student, program, and term. | 9.5.4; section 7 | No live UA connection; repeated processing does not create duplicate official events. Depends on BE-026. |
| [ ] BE-028 | Missing | P2 | **Official admitted-student records** — Create the official record with personal data, NetID, program/campus/term, tuition per unit, education/transcript linkage, ethnicity, and creation time. | 9.5.5; section 7 | Apply the agreed admission/acceptance trigger; preserve records and file access; prevent duplicates and unauthorized retrieval. Includes the emulated accepted-student list. |
| [ ] BE-029 | Partial | P3 | **Expanded application search/filter APIs** — Eight filters work; support the broader required personal/education/supplemental fields, decisions, and exact typed comparisons. | 9.2.7; 9.1.11; 9.6.2 | Combine filters without bypassing ownership/assignment constraints; validate supported fields/types and parameter handling. |
| [ ] BE-030 | Partial | P3 | **Complete report queries and CSV data** — Current/Status summaries exist. Supply all required permitted report fields and accepted, denied/deferred, and pending/in-review subsets plus matriculation counts. | 9.1.12; 9.6.1; 9.6.3–9.6.5; 8.7 | GUI JSON and CSV agree for identical filters; required education/payment/supplemental data is present; privacy permissions are preserved. Document/file fields need an agreed safe representation. |
| [ ] BE-031 | Partial | P3 | **Tailored report field-selection API** — Fixed CSV projection exists; allow requested report fields and all required tailored filters. | 9.6.2 | Validate an allowed field list and retain authorization, CSV quoting/formula protection, and matching JSON/CSV projection. |
| [ ] BE-032 | Missing | P3 | **Analytics aggregation endpoints** — Return chart-ready counts/groupings for program, ethnicity, legal residence, gender, campus, prior degree, previous UA degrees, term, application state, and decision. | 9.6.6 | Counts match fixtures and filters, include applicable matriculation metrics, and respect program permissions. Frontend owns chart rendering. |
| [ ] BE-034 | Unverified | P3 | **Deployment/security controls and backend privacy evidence** — Backend/deployment shared work: assess HTTPS termination, secure cookies in HTTPS deployment, storage/access protection, sensitive-data handling, and authorization evidence. HTTPS/H2 encryption are not configured in the baseline. | 8.8; 9.7.3–9.7.4 | Document and verify the agreed course deployment controls; keep secrets out of source/logs; do not claim legal certification. Infrastructure actions need coordination. |
| [ ] BE-035 | Unverified | P3 | **Backend scalability and database administration** — Measure representative concurrent requests and report queries; address per-application queries/locking if evidence warrants. Document authorized database access and backup/restore. | 9.7.1–9.7.2; 8.11 | Record dataset/concurrency/result evidence and demonstrate persistence/restore. Do not replace the database or normalize all JSON without a demonstrated need. |
| [ ] BE-036 | Unverified | P2 | **Configured SMTP/API integration verification** — Backend/deployment shared work: mocked SMTP exists; verify configuration and a reachable submission origin. Real sends require explicit recipient authorization. | 9.4.2–9.4.5; 9.5.2 | Record successful/failed configured delivery and correct public links; use a test inbox or mock service where appropriate. |
| [ ] BE-037 | Partial | P1 / ongoing | **Backend acceptance/regression tests** — Baseline CI passes 50 Java tests. Add dedicated report/CSV, recommendation-file, submitted-edit, new permission, full-validation, lifecycle, and new workflow cases. | All backend functional requirements | Added BackendFoundationTests and BackendPersistenceTests; final Maven result in BACKEND_TEST_RESULTS.md. Report/CSV, recommendation-file and future workflow gaps remain tracked. |
| [ ] BE-038 | Partial | P1 / ongoing | **Backend API/schema documentation and CI evidence** — Keep API routes, payloads/errors, data changes, environment configuration, test evidence, and remaining backend tasks current; remove stale submission-missing claims when editing repository docs. | 8.12; 9.7.1; supports all backend requirements | Added API/schema/compatibility handoff, current tracker and test evidence. Updated stale submission/upload claims. Future increments still need their own docs and tests. |
| [ ] BE-039 | Decision needed | P3 | **Catalog visibility API policy** — Spec says any user can view degrees; baseline excludes IT/REFERENCE and scopes staff catalogs. Confirm catalog metadata visibility separately from private applicant data. | 9.1.10; 8.9; 9.7.8 | Record the agreed public/authenticated role policy; update only catalog permissions and tests as appropriate. |
| [ ] BE-040 | Decision needed | P2 | **Reviewer scoring interpretation** — Recommendation ratings exist. Confirm whether the high-level scoring requirement additionally requires numerical scores/rubrics. | 8.5.4; 9.3.2 | If required, add validated scoring fields/rubric and authorized persistence; otherwise record that recommendation ratings satisfy the agreed scope. |

## Backend capabilities already implemented

| Task | Status | Priority | Backend deliverable / current gap | Requirements | Completion evidence |
|---|---|---|---|---|---|
| [x] BE-007 | Complete | P1 | **Program tuition and additional requirements** — Store/return tuition per unit for residents/non-residents including foreign applicants, and distinguish other specific requirements where required. | 9.5.1; 9.5.5; 9.2.4 | Tuition rates and separate other requirements persist through additive migration; program-scoped read/update APIs, amount validation and restart test. See BACKEND_INCREMENT_1.md. |
| [x] BE-008 | Complete | P1 | **Machine-readable tailored questions and requirements** — Free text exists. Expose identifiable program questions, requiredness, answer rules, and any conditional rules needed for tailored applications. | 9.1.7–9.1.8; 9.2.4–9.2.5 | Typed question definitions, required/conditional rules, numeric/text/choice validation and answer validation implemented. Legacy text retained; frontend handoff documented. |
| [x] BE-012 | Complete | P1 | **Applicant supporting-document APIs and storage** — Add upload/list/download and agreed replace/delete behavior for transcripts, CV/resume, essays, and English-test evidence, bound to each application. | 8.3; 8.3.2; 9.1.5; 9.2.3 | Application-scoped multipart upload, metadata list, download, atomic replace and delete; role/ownership, type/size and restart tests. |
| [x] BE-033 | Complete | P2 | **Revoke existing sessions after password reset/change** — Password recovery currently leaves previous sessions alive. Add session revocation after credential changes. | 9.7.3; 9.7.7; supports 9.1.3 | Password-version-bound real sessions revoke on the next request after self-change, recovery and administrator reset; multi-session login tests. |
| [x] BE-001 | Complete | — | **Account registration and storage** — Required account fields, hashed passwords/answers, default student role, and pending approval already exist. | 9.1.1; 9.2.1; 9.7.6 | Keep registration/pending-access regression tests passing. |
| [x] BE-002 | Complete | — | **Login, approval, lockout, and recovery** — Approval/rejection history, five-failure lockout, and two-answer recovery exist. | 9.1.2–9.1.3; 9.7.5–9.7.8 | Keep credential, rejection, approval, and recovery tests passing. Session revocation is BE-033. |
| [x] BE-004 | Complete | — | **Enforce record ownership and confidentiality** — Owner-only applicant data, assigned advisor/reviewer reads, and confidential reviews/letters are already enforced. | 8.8–8.9; 9.2.6; 9.2.8; 9.3.1; 9.7.7–9.7.8 | Retain negative authorization tests on every new read/write/download route. |
| [x] BE-006 | Complete | — | **Core degree-program CRUD and catalog API** — Admin CRUD and assigned-advisor updates store core program fields and return catalog details. | 9.1.7–9.1.8; 9.1.10; 9.2.4–9.2.5 | Keep program reads/updates scoped. Advisor creation is BE-005; tuition/questions are BE-007–008. |
| [x] BE-009 | Complete | — | **Application draft creation, storage, and edits** — Owner/admin drafts and pre-decision edits exist, with final-decision guards and duplicate active-application handling. | 9.1.6; 9.2.3; 9.4.1 | Preserve submitted-application editing until final decision; add explicit regression evidence in BE-037. Advisor edits are BE-005. |
| [x] BE-014 | Complete | — | **Atomic final submission and timestamps** — Submission saves current form fields, changes IN_PROCESS to SUBMITTED, writes submitted/update timestamps, and adds a portal message. | 9.1.5; 9.2.3 | Retain atomicity, ownership, deadline, and duplicate-submission checks. Completeness expansion is BE-011. |
| [x] BE-016 | Complete | — | **Reviewer assignments, recommendations, and progress** — Assigned reviews, comments, recommendations, and progress are stored and readable by authorized staff. | 9.3.1–9.3.2; 9.4.6 | Preserve confidential reads and authorization; deadlines/reminders are BE-022–023; broader author roles are BE-005. |
| [x] BE-018 | Complete | — | **Applicant status history and information requests** — Portal status/messages and open/resolved requests with due dates exist. | 8.4.1; 9.4.2 | Keep history and owner scoping. Email delivery is separate in BE-021. |
| [x] BE-019 | Complete | — | **Recommendation invitation backend** — Generated scoped login/code, expiry, resend/revocation, preview/SMTP modes, and delivery history exist. | 9.1.13; 9.4.2 | Keep invitation isolation and old-session/code revocation tests. Real configured delivery is BE-036. |
| [x] BE-020 | Complete | — | **Confidential recommendation text/file storage** — Typed and PDF/DOC/DOCX submissions, scoped download, and single-use invitations exist. | 9.1.13; 9.2.8 | Keep applicant exclusion. Add dedicated file-path regression tests in BE-037. |

## Source locations for implementation

| Task IDs | Main existing source areas |
|---|---|
| BE-001–005, BE-033, BE-039 | [AdmissionsService](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/AdmissionsService.java), [AccessControl](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/AccessControl.java), [ApiController](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/ApiController.java), [SecurityConfig](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/SecurityConfig.java) |
| BE-006–015 | [ApiController](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/ApiController.java), [ApplicationSubmissionController](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/ApplicationSubmissionController.java), [ApplicationTerminology](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/ApplicationTerminology.java), [schema.sql](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/resources/schema.sql) |
| BE-016–028, BE-040 | [WorkflowService](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/WorkflowService.java), [ApplicantDashboardService](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/ApplicantDashboardService.java), [RecommendationInvitationService](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/RecommendationInvitationService.java), [InvitationMailer](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/InvitationMailer.java), [RoleController](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/RoleController.java) |
| BE-029–032 | [ApplicationSearchService](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/ApplicationSearchService.java), [WorkflowService](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/WorkflowService.java), [RoleController](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/java/edu/arizona/gdas/RoleController.java) |
| BE-034–038 | [application.properties](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/resources/application.properties), [schema.sql](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/main/resources/schema.sql), [Java tests](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/src/test/java/edu/arizona/gdas), [CI](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/.github/workflows/build.yml), [docs](https://github.com/JoseACorrales9/SFWE403Group8/blob/b6d91924a63012d5341ed8bbc22a8fb57e91bfd4/docs) |

## Dependencies and suggested work sequence

| Step | Backend tasks | Dependency / handoff |
|---|---|---|
| 1. Agree policy and API contracts | SCOPE-01–04; BE-005, BE-008, BE-010, BE-015, BE-039–040 | Agree scope, authorization, state names, question schemas, field names, and error responses with team. Do not block independent document/persistence work on unrelated policy questions. |
| 2. Complete application data | BE-003, BE-005, BE-007–008, BE-010–013 | Frontend receives data/question/document/payment API contracts; do not assign its form controls to Jose. |
| 3. Complete review workflow | BE-015, BE-017, BE-021–024, BE-036 | Review emails/reminders depend on due dates, assigned reviewers, and configured delivery. Keep private and applicant messages separate. |
| 4. Complete admission processing | BE-025–028 | Formal letters depend on recorded decisions; intent requires prior admission; Registrar simulation follows intent. Student-record creation uses the agreed trigger and tuition/document data. |
| 5. Complete reporting | BE-029–032 | Full reports rely on complete application/payment/student records. Frontend uses JSON and aggregate API output to build tables/charts. |
| 6. Verify and document | BE-033–038 | Add tests/docs with every increment; collect deployment/scalability evidence when the relevant environment is ready. |

## Frontend and shared boundaries

| Feature | Jose's backend responsibility | Frontend / other responsibility |
|---|---|---|
| Registration/account administration | Account APIs, validation, approval, role checks, persistence | Forms, controls, visual feedback |
| Program forms/catalog | Program/question/tuition contracts and scoped CRUD | Catalog layout and dynamically rendered question controls |
| Application submission | Draft/submission APIs, requiredness, conditional validation, state rules | Form layout, required markers, confirmation dialog, presentation of server errors |
| Supporting files and recommendation letters | File storage, safe type/size handling, scoped upload/download APIs | File picker, progress/status display, download links |
| Reviews/messages/deadlines | Assignments, private/public messages, decisions, due dates, notification processing | Staff screens, inbox layout, action buttons |
| Formal decision letters | Authoritative content, generated printable artifact, delivery recording | Print/download controls; administrator handles physical mailing |
| Acceptance/student records | Intent endpoint, lifecycle, official records, Registrar simulation | Acceptance screen and student-record display |
| Reports | Authorized detailed queries, selected columns, filters, CSV export | Report controls and rendered tables |
| Analytics | Correct filtered grouping/count APIs | Chart components, colors, axes, responsive rendering |
| Cross-device access | Reachable/authenticated API behavior and deployment configuration | Browser/device rendering and interaction checks |
| Security/deployment | Session/authorization controls, safe data handling, backend configuration | Hosting/TLS/network infrastructure is shared; frontend owns client presentation |
| Documentation/testing | API/schema/configuration docs, Java/API tests and backend CI evidence | User guides, UI/Node/browser tests; full workflow acceptance is shared |

## Scope decisions tracked separately

- [ ] **SCOPE-01 — Scholarship requirements.** Sections 8.1/8.3–8.6 mix scholarship creation/search, sponsor communication, matching, awards, and disbursement into graduate admissions. These are not implemented and are not assumed out of scope. Obtain an instructor/team decision. If included, add backend tasks for scholarship definitions/search, eligibility matching/prescreening, sponsor notifications, awards, and disbursement reports. Live financial-aid integration remains a future enhancement.
- [ ] **SCOPE-02 — Permissions and lifecycle terminology.** Agree advisor/admin/IT capabilities, catalog visibility, Recommend versus ADMIT, DO_NOT_RECOMMEND versus Deny, deferral behavior, and Intent to Matriculate. BE-005/015/024/026/039 and relevant tests depend on the applicable decisions.
- [ ] **SCOPE-03 — Review scoring.** Confirm whether recommendation ratings meet 8.5.4 or a separate scoring rubric is required. Tracked as BE-040.
- [ ] **SCOPE-04 — Payment evidence.** Agree course simulation, recorded fields/status, and whether payment is a submission prerequisite. Do not assume a live charge or store sensitive payment-card data.
- **Confirmed from the source:** no live University of Arizona SIS/Registrar/database integration is required for the initial release. BE-027 must simulate the Registrar notification. This does not remove the official student-record requirement.

## Backend requirement coverage index

| Requirements | Tracked backend responsibility |
|---|---|
| 9.1.1–9.1.4; 9.2.1–9.2.2 | BE-001–005; BE-033 |
| 9.1.5–9.1.6; 9.2.3; 9.4.1 | BE-005; BE-008–015 |
| 9.1.7–9.1.8; 9.1.10; 9.2.4–9.2.5; 9.5.1 | BE-005–008; BE-039 |
| 9.1.9; 9.2.6; 9.3.1–9.3.3 | BE-004–005; BE-015–017; BE-040 |
| 9.1.13; 9.2.8; 9.4.2 | BE-011–012; BE-015; BE-018–020; BE-036–037 |
| 9.4.3–9.4.6 | BE-016–017; BE-021–024; BE-036 |
| 9.5.2–9.5.5 | BE-007; BE-015; BE-024–028 |
| 9.1.11–9.1.12; 9.2.7; 9.6.1–9.6.6 | BE-005; BE-029–032 |
| 8.8–8.9; 8.11–8.12; 9.7.1–9.7.9 | BE-001–005; BE-033–039; shared boundaries above |
| Scholarship clauses in section 8 | SCOPE-01; conditional backend tasks only after scope decision |
| Future external integration clauses | Recorded as deferred; BE-027 simulation remains required |

## Change log

| Date | Baseline / changes | Evidence |
|---|---|---|
| 2026-11-23 | Created backend ownership tracker; marked existing functionality and outstanding work. No repository implementation changes. | Reviewed main b6d9192; matching CI 50 Java tests passed; prior local 14 JavaScript tests passed. |
| 2026-11-23 | Backend increment 1 ZIP from baseline b6d9192: completed BE-007/008/012/033; advanced BE-010/011/037/038. | Local implementation; see BACKEND_TEST_RESULTS.md for checks. No remote implementation commit or PR. |

When updating a task, preserve its BE ID and record the implementation commit, test result, date, and any frontend contract change here. Mark complete only the listed backend deliverable; leave unrelated frontend acceptance outside Jose's assignment.

