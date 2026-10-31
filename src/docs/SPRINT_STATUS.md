# Sprint traceability — version 0.1

Original v0.1 sources, as reported by its author: two sprint screenshots, a full SXFT8 board PDF and the UA-GDAS ConOps/Requirements. This correction package reviewed the current Drive source snapshot, attached requirements PDF and four-task screenshot. Full Jira descriptions and acceptance criteria were not supplied for this review. No Jira status has been changed. “Implemented” below means this increment contains code, not instructor acceptance.

| Sprint | Jira | Implementation / evidence | Remaining work |
|---|---|---|---|
| 1 | SXFT8-31 | Detailed scope proposal and errata in SXFT8-31-SCOPE-DECISION.md | Team/instructor decision remains pending |
| 1 | SXFT8-32 | Separate status/decision columns and proposed vocabulary | Approve vocabulary; implement transitions |
| 1 | SXFT8-33 | Spring MVC/service/JDBC/browser skeleton | Team review |
| 1 | SXFT8-34 | Accounts/programs/applications/messages/invitations schema | Normalize education/references/documents; diagram/review |
| 1 | SXFT8-35 | Maven verification, JUnit tests, GitHub Actions workflow | Run CI in the team repository; agree quality gate |
| 1 | SXFT8-36 | Opt-in JSON dataset: 16 accounts, 5 programs, 7 snapshots, 3 evaluator assignments, 1 active student; EmulatedDataTests | Review fixture representativeness; snapshots do not implement lifecycle transitions |
| 1 | SXFT8-37 | SXFT8-37-TRACEABILITY.md inventories all 50 section 9 requirements and decomposes 9.1.7 | Add any unseen Jira acceptance criteria and maintain evidence |
| 1 | SXFT8-10 | Pending registration and hashed secrets; registrationIsPendingAndHashesSecrets | Full Jira acceptance review |
| 1 | SXFT8-11 | Login, approval and five-attempt lockout; fifthFailureLocksEvenCorrectPassword, realLoginAndApprovalWorkflow | Browser acceptance review |
| 1 | SXFT8-24 | H2 account persistence and restricted API projection | Manual restart demonstration |
| 2 | SXFT8-38 | Admin approval form and enforcement | Full approval acceptance review |
| 2 | SXFT8-39 | Applicant ownership/admin restrictions; applicantCannotManageUsersOrPrograms, ownerIsolationAndDraftPersistence, disabledSessionCannotReadRecords | Program creation/assignment matrix now tested; reviewer application assignments and other workflows remain |
| 2 | SXFT8-40 | Draft status, decision and invitation message display | Full lifecycle/status notifications |
| 2 | SXFT8-41 | Random hashed expiring invitation issuance | Redemption, expiry/use enforcement, delivery and recommender workflow |
| 2 | SXFT8-12 | Two-answer password recovery; recoveryNeedsBothAnswers | Revoke all sessions after reset; review recovery UX |
| 2 | SXFT8-13 | Admin edits profile, roles, password and lockout | Full field validation and acceptance tests |
| 2 | SXFT8-14 | Draft form for personal, education, statement and references | Structured repeating education/references, uploads, payment simulation, submission validation |
| 2 | SXFT8-15 | Owner/admin draft editing, final-decision guard | Submitted-application editing and concurrency/version handling |
| 2 | SXFT8-16 | Complete 9.1.7 field groups, scoped advisors, multiple offerings, validation and tests | Team/Jira acceptance review; remaining platform checks listed in TEST_RESULTS.md |
| 2 | SXFT8-17 | Administrator/assigned-advisor editing, used-offering protection | Application requirement versioning; remaining full-story acceptance |
| 2 | SXFT8-19 | Catalog includes full program template and campus/term pair selection | Full-story acceptance beyond the assigned-task checks |
| 2 | SXFT8-25 | H2 application draft storage; ownerIsolationAndDraftPersistence | Structured full application and document persistence |
| 2 | SXFT8-26 | Program persistence, relational offering pairs, migrations and restart tests | Full-story acceptance review |

## Requirements and automated checks

- 9.1.1 / 9.2.1: registrationIsPendingAndHashesSecrets.
- 9.1.2: fifthFailureLocksEvenCorrectPassword, successfulLoginClearsFailures, realLoginAndApprovalWorkflow.
- 9.1.3: recoveryNeedsBothAnswers.
- 9.7.6–9.7.8: anonymousAndCsrfRequestsDenied, applicantCannotManageUsersOrPrograms, disabledSessionCannotReadRecords.
- 9.1.5–9.1.6 / 9.2.3: ownerIsolationAndDraftPersistence covers draft storage and object ownership only.
- Recommendation invitation: ownerIsolationAndDraftPersistence checks token hashing and future expiry, not redemption.

## Next implementation order

1. Review scope/state decisions and run the local demo with the team.
2. Complete normalized application fields, uploads and required-field validation.
3. Extend the implemented program permissions to assigned application-review workflows and test those separately.
4. Complete secure invitation redemption and reference submission.
5. Add submission/status transitions, expand integration tests, and collect Jira evidence.

## October 28 assigned-task correction package

See SXFT8-31-SCOPE-DECISION.md, SXFT8-36-EMULATED-DATA.md, SXFT8-37-TRACEABILITY.md, SXFT8-16-ACCEPTANCE.md and TEST_RESULTS.md for the current proposed changes and executed evidence. No Drive or Jira state was changed. Original nine tests remain and new checks are additive.
