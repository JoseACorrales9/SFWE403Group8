> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# Sprint traceability — version 0.1

Sources: the two sprint screenshots supplied by Jose, the full SXFT8 board PDF and UA-GDAS ConOps/Requirements. Issue titles are visible; full Jira descriptions and acceptance criteria were not supplied. No Jira status has been changed. “Implemented” below means this increment contains code, not instructor acceptance.

| Sprint | Jira | Implementation / evidence | Remaining work |
|---|---|---|---|
| 1 | SXFT8-31 | Scope conflict documented in ARCHITECTURE.md | Team/instructor decision |
| 1 | SXFT8-32 | Separate status/decision columns and proposed vocabulary | Approve vocabulary; implement transitions |
| 1 | SXFT8-33 | Spring MVC/service/JDBC/browser skeleton | Team review |
| 1 | SXFT8-34 | Accounts/programs/applications/messages/invitations schema | Normalize education/references/documents; diagram/review |
| 1 | SXFT8-35 | Maven verification, JUnit tests, GitHub Actions workflow | Run CI in the team repository; agree quality gate |
| 1 | SXFT8-36 | Three explicitly emulated programs and bootstrap admin | Representative applicants, reviewers and lifecycle records |
| 1 | SXFT8-37 | This issue-to-test mapping | Expand to every acceptance criterion |
| 1 | SXFT8-10 | Pending registration and hashed secrets; registrationIsPendingAndHashesSecrets | Full Jira acceptance review |
| 1 | SXFT8-11 | Login, approval and five-attempt lockout; fifthFailureLocksEvenCorrectPassword, realLoginAndApprovalWorkflow | Browser acceptance review |
| 1 | SXFT8-24 | H2 account persistence and restricted API projection | Manual restart demonstration |
| 2 | SXFT8-38 / GDAS-009 | Admin Approve/Reject actions, pending/rejected access enforcement, persistent decision history, and login after approval; acceptance tests listed below | Browser acceptance review |
| 2 | SXFT8-39 / GDAS-013 | Backend role/record restrictions, assignments, review/status/decision controls, support and reference workflows; RoleAccessTests | Stakeholder confirmation of proposed rules in RBAC.md; browser acceptance |
| 2 | SXFT8-40 / GDAS-026 | Owner-only dashboard, canonical state labels, deadlines, information requests and timestamped messages; ApplicantDashboardTests and dashboard.test.cjs | Browser acceptance; confirm GDAS-002 vocabulary with stakeholders |
| 2 | SXFT8-41 / GDAS-027 | Advisor/admin issuance, scoped login/code, deadline email, expiry/resend revocation and delivery history; RecommendationInvitationTests, InvitationMailerTests, invitations.test.cjs | Configure and exercise real SMTP; browser acceptance; confirm policy assumptions in RECOMMENDATION_INVITATIONS.md |
| 2 | SXFT8-12 | Two-answer password recovery; recoveryNeedsBothAnswers | Session revocation implemented in backend increment 1; review recovery UX |
| 2 | SXFT8-13 | Admin edits profile, roles, password and lockout | Full field validation and acceptance tests |
| 2 | SXFT8-14 | Draft form for personal, education, statement and references | Backend now adds structured education/references, uploads and expanded validation; frontend handoff and payment policy remain |
| 2 | SXFT8-15 | Owner/admin draft editing, final-decision guard | Submitted-application editing and concurrency/version handling |
| 2 | SXFT8-16 | Administrator program creation | Advisor permissions, multiple campuses/terms, acceptance tests |
| 2 | SXFT8-17 | Administrator program editing | Advisor permissions, application requirement versioning |
| 2 | SXFT8-19 | Catalog, requirements, deadline and fee | Multi-campus/term selection and browser acceptance |
| 2 | SXFT8-25 | H2 application draft storage; ownerIsolationAndDraftPersistence | Structured full application and document persistence |
| 2 | SXFT8-26 | Program persistence and seeded examples | Multi-campus/term relational model |

## Requirements and automated checks

GDAS-027 acceptance mapping (details in RECOMMENDATION_INVITATIONS.md):

- Unique, expiring and applicant-bound: integration tests verify separate credentials, hashed storage, deadline cap, scoped login and single-use submission.
- Email link/deadline: integration tests inspect the full email; mail adapter unit tests verify the SMTP message and failure handling.
- Resend controls old codes: actual login/session tests verify old credentials and sessions fail even when replacement delivery fails.
- Delivery status: integration tests cover committed PENDING attempts, PREVIEW/SMTP_ACCEPTED/FAILED results and persisted history; UI tests cover display and resend.

GDAS-026 acceptance mapping (details in APPLICANT_DASHBOARD.md):

- Applicant applications only: `dashboardContainsOnlyTheCurrentApplicantsApplicationsAndExplicitFields`, `recordAuthorizationAppliesToReadsRequestCreationAndResolution`.
- Canonical current state: `statusAndDecisionLabelsFollowCanonicalWritesAndRefreshImmediately`.
- Outstanding actions/deadlines: `outstandingRequestsShowDeadlinesAndResolutionRemainsInHistory` plus UI behavior tests.
- No internal reviewer comments: `internalReviewerCommentsAndLettersAreAbsentFromEveryApplicantReadPath` verifies all applicant application read routes and denial of private endpoints.

GDAS-013 uses the Release Plan responsibilities supplied with the request. RoleAccessTests covers student ownership, assigned advisor access, assigned reviewer comments/recommendations/progress, reference-only letter submission, Graduate College administration and restricted IT support. It also tests backend denials independently of UI controls. Detailed rules and stakeholder assumptions are in RBAC.md.

GDAS-009 acceptance criteria were supplied for this increment:

- Pending accounts cannot use protected features: `pendingAccountsCannotUseProtectedFeatures`, `realLoginAndApprovalWorkflow`.
- Authorized admin can approve or reject: `reviewAndHistoryRequireAnActiveAdministrator`, `rejectionIsRecordedAndRecoveryCannotEnableAccount`, `invalidReviewsAndSelfRejectionDoNotChangeAccounts`.
- Approval action is recorded: `realLoginAndApprovalWorkflow`, `repeatedDecisionsAreIdempotentAndHistoryIsPreserved`, `profileApprovalChangesAreAuditedAndFailedEditsRollBack`.
- Approved user can authenticate: `realLoginAndApprovalWorkflow` exercises the approval HTTP endpoint, actual login and protected requests.
- Revoked access also applies to existing sessions: `rejectionRevokesAnExistingSession`.

- 9.1.1 / 9.2.1: registrationIsPendingAndHashesSecrets.
- 9.1.2: fifthFailureLocksEvenCorrectPassword, successfulLoginClearsFailures, realLoginAndApprovalWorkflow.
- 9.1.3: recoveryNeedsBothAnswers.
- 9.7.6–9.7.8: anonymousAndCsrfRequestsDenied, applicantCannotManageUsersOrPrograms, disabledSessionCannotReadRecords.
- 9.1.5–9.1.6 / 9.2.3: ownerIsolationAndDraftPersistence covers draft storage and object ownership only.
- 9.1.13 / 9.4.2: RecommendationInvitationTests covers issuance, scoped sign-in, submission, expiry, resend, delivery history and authorization; InvitationMailerTests covers the SMTP adapter.

## Next implementation order

1. Review scope/state decisions and run the local demo with the team.
2. Complete normalized application fields, uploads and required-field validation.
3. Confirm the GDAS-013 proposed permission matrix and status/decision vocabulary in RBAC.md.
4. Validate invitation email delivery with the team's SMTP configuration, confirm invitation policy assumptions and implement recommendation attachments if required by their separate story.
5. Connect the new backend contract to frontend forms, confirm payment/lifecycle policies and collect Jira evidence.


## MVP 1 / MVP 2 scope audit update (2026-10-29)

The uploaded source package was reviewed against the feature list used for the MVP 1 / MVP 2 demonstration plan. The following incremental functionality has been added to the source in this update:

- Application filtering (ConOps 9.1.11): filters authorized application records by degree program, applicant name, applicant gender, legal residence, campus, term, status and decision. The result set is restricted by the signed-in user's existing role/ownership/assignment permissions.
- Application reports (ConOps 9.1.12): adds online detailed reports and CSV export, with Current Applicants and Status report modes and the supported application filters. Reports are administrator-only; application filtering remains scoped to each user's role and assignments.
- Recommendation file upload (ConOps 9.1.13): reference invitees can type a letter or upload PDF/DOC/DOCX up to 10 MB. Authorized staff can download an uploaded file.

The October update and TEST_RESULTS.md describe historical snapshots. Current backend automated verification is in BACKEND_TEST_RESULTS.md; full browser acceptance and new frontend integration remain separate.

Still outstanding or requiring confirmation:
- Atomic student final submission and expanded backend validation are implemented. The frontend needs the expanded data/file controls; see BACKEND_INCREMENT_1.md.
- Supporting-document APIs now cover transcripts, CV/resume, essays and English proficiency. Payment simulation and its policy remain outstanding.
- Actual SMTP delivery requires team-provided SMTP credentials and a publicly reachable HTTPS deployment; local preview mode is not email delivery.
- The ConOps decision terminology differs from the codes currently used by the application (`ADMIT` vs. `RECOMMEND`, and the presence of `UNDECIDED`). The current implementation preserves the existing code vocabulary pending team/instructor confirmation.
- The full Jira issue descriptions and acceptance criteria were not included in this source package. Confirm each Jira story's release assignment and acceptance criteria before marking it Done.

No Jira statuses or remote GitHub branches were changed by this local source update.

