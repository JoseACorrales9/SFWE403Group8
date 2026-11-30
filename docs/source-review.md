> Original input review of the pinned GitHub base. For the delivered implementation, read [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md).

# UA-GDAS requirements implementation review

Review date: November 29, 2026 (America/Phoenix).  
Repository: [JoseACorrales9/SFWE403Group8](https://github.com/JoseACorrales9/SFWE403Group8).  
Reviewed branch: `main`, pinned to commit [`553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6`](https://github.com/JoseACorrales9/SFWE403Group8/commit/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6), “fixing tests and mvn verify.”  
Authority: **UA-GDAS System ConOps and Requirements (1).pdf**, revision 1.0. Section 9 is the detailed specification; section 8 is cross-checked below. This review does not change source code, GitHub issues, or Jira statuses.

## Overall assessment

The account, program, application, document, reviewer and recommendation foundations are implemented. The system can register and approve applicants, preserve drafts, validate and submit applications, enforce ownership and assignments, collect confidential reference letters, record reviews, show portal messages, and produce basic CSV reports.

It does **not yet implement the complete graduate admissions lifecycle**. Major remaining work includes application payment records, several required staff permissions, private staff communication, applicant/reviewer/College notification emails, review deadlines and reminders, formal decision letters, applicant acceptance and Intent to Matriculate, simulated Registrar notification, admitted-student records, complete reports, and graphical analytics.

The matrix below evaluates 50 numbered section 9 requirements as whole requirements: **19 Met, 23 Partial, 7 Missing, 1 Unverified**. A partially implemented requirement remains Partial even when most of its fields work. Counts are a traceability aid, not an effort estimate or percentage of project completion.

- **Met:** The described capability is present; representative automated evidence supports it. This is not a claim that every edge case has passed stakeholder acceptance.
- **Partial:** A meaningful portion exists, but at least one specified field, role, output or workflow is missing.
- **Missing:** The required capability has no corresponding implementation in the reviewed source.
- **Unverified:** Adequate implementation or acceptance evidence is unavailable, particularly for performance.

## Verification performed

All 68 tracked files were retrieved from the pinned GitHub commit and checked against their Git blob SHA-1 values before inspection. Source, schema, frontend handlers, tests and current configuration were reviewed directly; older status documents were not accepted as proof of completion.

| Check | Result | What it establishes |
|---|---|---|
| GitHub Java verification for reviewed commit | Passed | [Workflow run 46343056840](https://github.com/JoseACorrales9/SFWE403Group8/actions/runs/46343056840) completed successfully. |
| Fresh local Maven `clean verify` | Passed: 71 tests, 0 failures, 0 errors, 0 skipped | Exact source compiles, tests and packages under JDK 21, targeting Java 17. Cached Maven dependencies were used offline. |
| JavaScript tests | Passed: 14 tests | Existing dashboard/invitation interaction tests pass. These use DOM stand-ins. |
| Existing input-form DOM check | Passed | Structured education/reference entry, conditional and typed answers, draft payload, multipart wiring, tuition/questions and password form wiring. This uses jsdom. |
| Application startup | Passed | Built application starts with a temporary in-memory H2 database and an explicit fictional bootstrap password. |
| Direct HTTP workflow | Passed: 38 checks | Tests the running application with fictional data and email preview mode. Includes positive workflows and confirmation of specific gaps; these are audit assertions, not 38 additional committed repository tests. |
| Actual browser walkthrough / mobile rendering | Not completed | Local browser executable was unavailable, and the available cloud browser denied access to the local application by policy. DOM checks are not visual browser acceptance. |
| Real SMTP delivery, production deployment, FERPA compliance, load testing | Not verified | Existing mail tests use mocks; default mode previews invitations. |

The local runtime initially provided a Java runtime without the compiler needed for the build. Using the available complete JDK resolved that environment issue without modifying the project.

## Requirement-by-requirement matrix

Evidence codes refer to the pinned source links in the evidence index. Backend work is explicitly identified even when its requirement appears in a frontend section.

### 9.1 Front end functional requirements — PDF pages 17–21

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.1.1 Create Account | Met | Form captures username/password, two security questions/answers, names, optional NetID, phone and email. Account begins as a pending student. | E1, E2, T1 |
| 9.1.2 User Login | Met | Username/password sign-in, approval enforcement and lockout after five failed attempts. | E1, E3, T1 |
| 9.1.3 Change Password | Met | Both security answers are checked for recovery; incorrect answers prevent reset. Signed-in current-password change also exists. Bootstrap administrator recovery is deliberately unavailable. | E1, E2, T1, T3 |
| 9.1.4 Update User Information | Partial | Admin lists accounts and updates role, approval, password and contact fields. NetID is not handled by the admin edit endpoint. Complete the agreed administrator-editable account contract. | E2 |
| 9.1.5 Student Application GUI | Partial | Expanded personal information, repeating education/reference records, supplemental data, program questions, file uploads, draft saves and submission exist. No dedicated application payment information capture or workflow. Supporting transcripts are linked to the application rather than individual education records. | E1, E2, E4, E5, E6, T3 |
| 9.1.6 Modify Student Application | Met | Applicant owner and admin can edit before a final decision, including after submission. Final decisions block further writes. | E2, E5, E7 |
| 9.1.7 Create New Degree Program Application GUI | Partial | Admin creation and tailored requirements exist. The specified advisor creation path is denied by backend permissions and absent from navigation. | E1, E2, E7, E8 |
| 9.1.8 Modify Existing Degree Program GUI | Met | Admin and assigned advisor edit program fields, tuition, other requirements, typed questions and required document categories. Separate forms/APIs provide the full edit capability. | E1, E2, E8, T3 |
| 9.1.9 Application Reviewer GUI | Partial | Assigned reviewers enter private comments/recommendations; applicants cannot retrieve them. Admin/advisor can view review progress but cannot author the internal reviews/comments specified for those roles. | E1, E7, E9, T2 |
| 9.1.10 View Graduate Degrees GUI | Partial | Catalog and detail view exist. IT/REFERENCE roles cannot view it; advisor/reviewer catalogs are assignment-limited. Detail view omits the separately stored `other_requirements` and structured question definitions. Resolve “any user” against authenticated-access/privacy requirements, then expose the agreed catalog metadata. | E1, E7, E8 |
| 9.1.11 Filter Specified Scholarships for Viewing GUI | Partial | Graduate application filters implement degree, applicant, gender, residence, campus, term, status and decision. Intent to Matriculate is absent; recommendation/final-decision terms also need an explicit mapping. Private results correctly remain role-scoped. | E1, E10, E11 |
| 9.1.12 Generate Reports GUI | Partial | Administrator online Current/Status reports and CSV export exist. Required intent decision/filter is absent, and richer report requirements elsewhere in the PDF are incomplete. | E1, E9, E11 |
| 9.1.13 Upload Letter of Recommendation | Met | Generated login and authorization code support typed text or PDF/DOC/DOCX upload. Submission consumes the invitation; restricted letter access is enforced. Actual email delivery remains deployment verification. | E1, E7, E12, T4 |

### 9.2 Back end functional requirements — PDF pages 21–24

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.2.1 Store User Account Information | Met | All listed account fields persist, including optional NetID; passwords and recovery answers are BCrypt hashes. Default role is Student; privileged role changes require admin. | E2, E13, T1 |
| 9.2.2 Manage User Accounts | Partial | Admin management exists. Authorized IT is restricted to lockout listing/unlock and cannot perform specified account management. Add agreed IT capabilities, editable NetID and account retirement/deactivation behavior. | E2, E7, T2 |
| 9.2.3 Store Graduate Program Application | Partial | JSON details, repeating education/reference data, documents, submission time, update time, program and lifecycle values persist. Dedicated payment data/status/reference contract is absent. Campus/term are read from the mutable program record rather than preserved as application choices/snapshots. | E2, E4, E5, E6, E10, E13 |
| 9.2.4 Store Graduate Degree Program Information | Met | Core fields plus tuition, separate other requirements, structured supplemental questions and document rules persist. | E2, E8, E13, T3 |
| 9.2.5 Retrieve / Manage Graduate Degree Program Requirements | Met | Admin and assigned advisors can retrieve/update current program requirements with server validation. | E7, E8, T3 |
| 9.2.6 Retrieve Graduate Degree Applications | Met | Admin can retrieve applications; advisors and reviewers are restricted by program/application assignments. Lists support degree filtering. | E2, E7, E10, T2 |
| 9.2.7 Filter Student Applicants | Partial | Eight fixed filters exist. Requirement says **any application field**; GPA, citizenship, education, ethnicity and supplemental answers are not generally filterable. Unknown filters are ignored rather than rejected. | E10 |
| 9.2.8 Store Letter of Recommendation | Met | Text/file letters persist with invitation/application linkage; applicant read/download access is denied. | E7, E12, E13, T2, T4 |

### 9.3 Evaluator review functional requirements — PDF page 24

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.3.1 Review Applications | Met | Reviewer access is limited to assigned applications and their authorized documents/letters. | E7, T2 |
| 9.3.2 Enter Final Review Recommendation | Met | Assigned reviewer stores comments plus RECOMMEND, DO_NOT_RECOMMEND or DEFER and progress. The UI uses DO_NOT_RECOMMEND for the negative reviewer recommendation; document its mapping to the PDF’s Deny terminology. These are separate from final College decisions. | E9, T2 |
| 9.3.3 Send Notification to Graduate Degree Advisor | Partial | Advisor can retrieve reviewer comments. There is no private two-way reviewer/advisor conversation or associated send/receive notification workflow. Applicant-visible messages must not be reused for confidential discussion. | E7, E9 |

### 9.4 Application processor functional requirements — PDF pages 24–25

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.4.1 Retrieve/Update Application for a Prospective Student | Partial | Owner/admin edits work. Assigned advisor/faculty edit is explicitly denied, despite the specified program-scoped permission. | E2, E7, T2 |
| 9.4.2 Prepare Application for Review | Met | Assigned advisor can inspect application, create an applicant-visible information request, and issue recommendation requests containing generated login/code, link and deadline. Invitation SMTP adapter exists; actual delivery is unverified. | E7, E12, E14, T4, T5 |
| 9.4.3 Application Communication with Applicant | Partial | Admin/advisor portal messages and information requests exist. Required applicant **email** communication is absent; the existing mailer is only called for recommendation invitations. | E9, E12, E14 |
| 9.4.4 Application Communication with Reviewer(s) | Missing | No review due-date model or ready-for-review email containing reviewer links and due date. | E7, E9, E13 |
| 9.4.5 Application Status Notification to Graduate College | Missing | No advisor department-decision submission/notification workflow or decision email to College admin. Only admin can set final decisions. | E9, E11 |
| 9.4.6 Monitor Review Committee Status | Partial | Staff can view assigned reviewers, recommendations and NOT_STARTED/IN_PROGRESS/COMPLETED status. Review deadlines and outstanding-review reminder sending are missing. | E7, E9, E13 |

### 9.5 Administrator processing functional requirements — PDF pages 25–27

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.5.1 Formally Create Graduate Degree Program | Met | Admin creates programs; assigned advisors can update listed degree fields, tailored requirements and resident/nonresident tuition. This supports administrator/advisor collaboration. The separate advisor creation gap is recorded under 9.1.7; this clause does not require an extra approval handoff. | E1, E2, E7, E8 |
| 9.5.2 Send Formal Application Status to Applicant | Missing | A portal decision message is not a program-specific official acceptance/rejection letter. Generate email plus printable hard-copy output and track delivery/printing. Physical mailing remains an administrative action. | E9 |
| 9.5.3 Process Applicant Acceptance Into a Degree Program | Missing | No applicant acceptance action or Intent to Matriculate state/transition. ADMIT alone does not satisfy this requirement. | E9, E11, E13 |
| 9.5.4 Notify Registrar of Applicant Intent to Matriculate | Missing | No persisted simulated Registrar notification. This requirement explicitly calls for simulation, not a live university connection. | E9, E13 |
| 9.5.5 Create Accepted Student Account | Missing | No admitted-student record/table or creation workflow containing the required personal, NetID, program/campus/term, tuition, education/transcript, ethnicity and creation-time information. Applicant login accounts do not replace this official record. | E13 |

### 9.6 Analytics engine functional requirements — PDF pages 27–33

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.6.1 Generate Current Graduate Application Report | Partial | Current report filters application rows and supports CSV. Its fixed projection omits much of the required personal, payment, education, reference and supplemental information. | E9, E10 |
| 9.6.2 Create Tailored Graduate Application Report | Partial | Fixed filters exist, but no user-selected output fields; many specified filters and Intent to Matriculate are absent. | E9, E10, E11 |
| 9.6.3 Accepted / Approved Application Report | Partial | Existing report can filter ADMIT, but it lacks the prescribed full data, department Recommend semantics, Intent to Matriculate and advisor report access. | E9, E10, E11 |
| 9.6.4 Denied or Deferred Application Report | Partial | DENY/DEFER filters exist. Required detailed personal, payment and education output and advisor access remain missing. A dedicated report type is optional if a complete filtered report meets the requirement. | E9, E10 |
| 9.6.5 Pending / In Review Application Report | Partial | IN_REVIEW and pending-state filters work. Required full data, references, supplemental records, payment and advisor access remain incomplete. | E9, E10 |
| 9.6.6 Generate a Graphical Analysis Report | Missing | No complete demographic/prior-degree/UA-degree/term/campus/status/decision aggregation API or chart view. Basic grouped status counts are insufficient for the specified graph comparisons. | E1, E9, E10 |

### 9.7 Non-functional requirements — PDF pages 33–34

| Requirement | Status | Implemented behavior and remaining work | Main evidence |
|---|---|---|---|
| 9.7.1 Integration / platforms and database access | Partial | Web app and responsive styles exist; H2 persists locally. Multi-browser, device/OS compatibility and an approved administrator database-access procedure still need demonstration. Live external university integration is separately deferred. | E1, E13, E15 |
| 9.7.2 Scalability | Unverified | No representative concurrency/load result. Search loads authorized applications and issues additional per-application queries before filtering; paging/query design needs measurement as data grows. | E7, E10 |
| 9.7.3 Security and Compliance | Partial | BCrypt, CSRF, sessions, CSP, scope checks and credential-change session invalidation exist. Default server is local HTTP, with no configured HTTPS deployment or secure-cookie deployment evidence. | E2, E3, E7, E15, T1–T4 |
| 9.7.4 Data Privacy Protections | Partial | Ownership/assignment restrictions and confidential letters/reviews are implemented and tested. Storage/backup protection, retention/access policy and privacy-compliance evidence are not established; no FERPA certification is claimed. | E3, E7, E13, E15 |
| 9.7.5 Username and Password | Met | Protected application/API operations require authenticated accounts; registration/recovery/static entry points are public as needed. | E3, T1 |
| 9.7.6 Account Creation | Met | Registration and administrator approval gate exist; local username and optional NetID follow the detailed account requirements. No live UA identity integration is required by section 7. | E2, E3, T1 |
| 9.7.7 Unauthorized Users | Met | Pending/disabled/locked accounts and unauthorized requests are denied on covered routes; existing-session revocation is tested. This is implementation evidence, not a guarantee against every possible vulnerability. | E2, E3, E7, T1–T4 |
| 9.7.8 Granted Permissions | Met | Ownership and program/application assignments restrict access; references cannot read applications and applicants cannot read private reviews/letters. Missing required privileges for some staff roles are tracked separately above. | E7, T2, T4, T5 |
| 9.7.9 User Support | Partial | Setup/API/workflow documentation and IT lockout support exist. Complete applicant/admin guidance, in-app help/support routes and evidence of stakeholder usability remain. | E1, E7, E16 |

## Section 8 cross-check and scope conflicts

Section 8 repeatedly refers to a scholarship system even though this project is graduate admissions. Those clauses are in the source PDF; they cannot simply be declared completed or silently discarded. The team/instructor should explicitly disposition them.

| Section 8 area | Current assessment |
|---|---|
| 8.1 Application management | Degree application customization exists; advisor creation and complete field/payment workflow gaps remain. |
| 8.1.1, 8.1.1.1, 8.1.1.2 Scholarship forms/annual management/search | No literal scholarship entity or annual award/search workflow. Scope conflict with section 9 graduate admissions; obtain a documented interpretation/change request. |
| 8.1.2 Applicant information | Core degree-application data exists. Student ID, major/minor, financial information and achievements are not all dedicated validated fields; clarify whether these scholarship-oriented fields remain mandatory beyond section 9. |
| 8.1.2.1 Applicant data management | Implemented foundation; incomplete payment and staff-edit behavior as above. |
| 8.1.2.2 Applicant search | Name filtering exists over authorized applications. Literal scholarship applicant searching depends on the scholarship scope decision. |
| 8.2 Role-specific interface | Role-sensitive navigation and student/admin/advisor/reviewer/reference/IT functions exist. Several required staff capabilities are restricted or missing. |
| 8.3 / 8.3.2 Document submission | Applicant supporting documents and confidential recommendation uploads exist. |
| 8.3.1 Scholarship creation by donor/sponsor | No donor/sponsor creation workflow or scholarship amount/disbursement/frequency model. Scope conflict. |
| 8.4 / 8.4.1 Applicant communication | Portal messages, status changes and requests exist; general applicant email/deadline notifications remain incomplete. |
| 8.4.2 Sponsor communication | No scholarship sponsor/donor communication workflow. Scope conflict. |
| 8.4.3 Reviewer/admin communication | Reviewer access exists; ready/review-due notification workflow is missing. |
| 8.5 / 8.5.1 Online review | Assigned reviewers access applications and provide recommendations. |
| 8.5.2 Pre-screen applicants | Completeness and typed-answer validation exists. No general eligibility matching/exclusion against program or scholarship criteria; free-text requirements do not constitute such an engine. Clarify required eligibility rules. |
| 8.5.3 Applicant matching list | No literal scholarship matching algorithm or approval of matches. Scope conflict. |
| 8.5.4 Reviewer scoring | Recommendation ratings and progress exist; no numerical rubric/score. “Scores or ratings” may be met by the rating, but confirm whether a numerical rubric is expected. |
| 8.5.5 Clarifying information | Admin/advisor requests exist; reviewers cannot directly request applicant clarification. Align permissions or document advisor-mediated interpretation. |
| 8.5.6 Final award selection | Admin admission decision exists; no literal scholarship panel/award selection. Scope conflict. |
| 8.6 Application acceptance | Decision visibility exists; formal letters and applicant acceptance remain missing. |
| 8.6.1 Disbursement reports | No scholarship fund-disbursement report. Scope conflict. |
| 8.6.2 Financial aid integration | Explicit future enhancement, not an initial-release completion blocker. |
| 8.7 Reporting and analytics | Partial summary/CSV output; full data, advisor access, demographic charts and matriculation totals remain. |
| 8.8 / 8.8.1–8.8.5 Security | Authentication/approval/scoping implemented; deployment/privacy verification incomplete. |
| 8.9 User roles | All named role codes exist. Required advisor/IT abilities still need alignment; IT account deletion/retirement is absent. |
| 8.10 Integration and 8.13 Interfaces | External university/student/financial integrations explicitly deferred. Keep simulated Registrar event required by 9.5.4. |
| 8.11 Scalability | Unverified; no load evidence. |
| 8.12 Training and documentation | Substantial project documentation exists; stakeholder support/training completion remains partial. |

## Backend implementation priorities for Jose

These priorities are suggested from dependency order, not estimates. Existing tracker IDs are retained so this review can be reconciled with `docs/BACKEND_TRACKER.md`; older count totals and dates in repository documents should not override current source evidence.

| Priority | Backend work | Existing tracker IDs | Required outcome |
|---|---|---|---|
| 1 | Align staff permissions and account updates | BE-003, BE-005 | Authorized IT management; admin NetID updates; assigned advisor application edits and program creation; admin/advisor private review/comment authoring; scoped advisor reports. Update tests that currently require these actions to be denied. |
| 1 | Complete application/payment data and lifecycle | BE-010, BE-011, BE-013, BE-015 | Explicit simulated payment record contract; preserve application campus/term; define department recommendation versus final College decision and allowed transitions. Clarify per-education transcript association. |
| 2 | Complete staff/applicant communication | BE-017, BE-021–BE-024 | Private reviewer/advisor conversation; applicant email; review due dates, reviewer-ready emails and reminders; advisor decision notification to College. Reuse invitation mail infrastructure with suitable templates and delivery history. |
| 2 | Finish admission and acceptance | BE-025–BE-028 | Formal email/print letters, applicant agreement/Intent to Matriculate, simulated Registrar event and official admitted-student record. Make processing idempotent and permission-scoped. |
| 3 | Expand filters, reports and analytics | BE-029–BE-032 | Typed field filters, validated requested output columns, complete JSON/CSV reports, advisor scope, chart-ready counts and matriculation metrics. Frontend owns graph rendering and report controls. |
| 3 | Deployment, performance, API documentation and acceptance | BE-034–BE-038 | Agreed HTTPS/storage/backup controls, controlled SMTP verification, representative load tests, updated API/schema docs and regression cases for new workflows. |

Backend tests passing does not establish that every PDF requirement is implemented. For example, `RoleAccessTests` deliberately expects advisor application edits and advisor reports to fail; those assertions pass while exposing a requirements mismatch.

The current application reports contain exactly these fixed CSV fields: `id`, `applicant_name`, `program_name`, `gender`, `residence`, `campus`, `term`, `status`, `decision`, `updated_at`, `submitted_at`. That is useful summary reporting, but it omits the full personal, education, payment, recommendation-contact and supplemental fields required by 9.6.

Frontend follow-up includes rendering the complete catalog requirements, expanding reporting/graphs, adding the acceptance and print-letter controls, and validating real desktop/mobile behavior. These should be tracked separately from Jose’s backend scope.

## Evidence index — exact reviewed commit

All links are pinned to the reviewed commit, not moving `main`.

| Code | Evidence |
|---|---|
| E1 | [Browser application handlers](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/resources/static/app.js) |
| E2 | [ApiController](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApiController.java) and [AdmissionsService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/AdmissionsService.java) |
| E3 | [SecurityConfig](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/SecurityConfig.java), [CredentialSessionFilter](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/CredentialSessionFilter.java) |
| E4 | [ApplicationValidationService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApplicationValidationService.java) |
| E5 | [ApplicationSubmissionController](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApplicationSubmissionController.java) |
| E6 | [ApplicationDocumentService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApplicationDocumentService.java) |
| E7 | [AccessControl](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/AccessControl.java) |
| E8 | [ProgramRequirementsService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ProgramRequirementsService.java) |
| E9 | [WorkflowService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/WorkflowService.java) |
| E10 | [ApplicationSearchService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApplicationSearchService.java) |
| E11 | [ApplicationTerminology](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApplicationTerminology.java) |
| E12 | [RecommendationInvitationService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/RecommendationInvitationService.java), [InvitationMailer](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/InvitationMailer.java) |
| E13 | [Database schema](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/resources/schema.sql) |
| E14 | [ApplicantDashboardService](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/java/edu/arizona/gdas/ApplicantDashboardService.java) |
| E15 | [Application configuration](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/main/resources/application.properties) |
| E16 | [README](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/README.md), [backend tracker](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/docs/BACKEND_TRACKER.md) |
| T1 | [AdmissionsTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/AdmissionsTests.java) |
| T2 | [RoleAccessTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/RoleAccessTests.java) |
| T3 | [BackendFoundationTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/BackendFoundationTests.java), [BackendPersistenceTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/BackendPersistenceTests.java) |
| T4 | [RecommendationInvitationTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/RecommendationInvitationTests.java), [InvitationMailerTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/InvitationMailerTests.java) |
| T5 | [ApplicantDashboardTests](https://github.com/JoseACorrales9/SFWE403Group8/blob/553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6/src/test/java/edu/arizona/gdas/ApplicantDashboardTests.java) |


## Running-application HTTP evidence

All checks used a new in-memory database, fictional local accounts and preview-only email. No real email was sent. A passed gap-confirmation check means the limitation was reproduced; it does not mean the feature is complete.

| Check | Result | Observation |
|---|---|---|
| Admin login | Passed | 204  |
| Register applicant | Passed |  |
| Pending approval blocks real login | Passed |  |
| Approve account | Passed |  |
| Approved applicant login | Passed |  |
| Signed-in program catalog | Passed |  |
| Create draft and deduplicate | Passed |  |
| Reject incomplete submission | Passed |  |
| Save and retrieve structured draft | Passed |  |
| Multipart TRANSCRIPT upload | Passed |  |
| TRANSCRIPT download bytes | Passed |  |
| Multipart RESUME upload | Passed |  |
| RESUME download bytes | Passed |  |
| Final submission succeeds without payment data | Passed | Confirmed payment implementation gap, not a determination that payment must gate submission. |
| Submission timestamp and status | Passed |  |
| Edit submitted application before decision | Passed |  |
| Create fictional advisor fixture | Passed |  |
| Assign advisor role | Passed |  |
| Assign program scope | Passed |  |
| Advisor login | Passed |  |
| Assigned advisor can retrieve application | Passed |  |
| Confirm gap: advisor application edit denied | Passed |  |
| Confirm gap: advisor reports denied | Passed |  |
| Portal clarification request | Passed |  |
| Applicant sees request | Passed |  |
| Recommendation invitation preview | Passed |  |
| Invitation credentials work | Passed |  |
| Reference has no application access | Passed |  |
| Store typed reference letter | Passed |  |
| Advisor sees stored letter | Passed |  |
| Applicant cannot read letters | Passed |  |
| CSV report works with 11 summary columns | Passed |  |
| Known applicant filter works | Passed |  |
| Confirm gap: unsupported citizenship filter ignored | Passed |  |
| Record final admission decision | Passed |  |
| Decision prevents subsequent application edits | Passed |  |
| Confirm no intent state accepted by existing status endpoint | Passed |  |
| Dashboard reflects admission | Passed |  |
