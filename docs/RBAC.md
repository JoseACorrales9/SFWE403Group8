# GDAS-013 / SXFT8-39: proposed role permissions

Implemented from the UA-GDAS Release Plan responsibilities supplied on 2026-10-28. The detailed text of requirements 8.8.5, 8.9, 9.4.1 and 9.7.8 was not available in the repository. The rules below are proposed implementation rules, not stakeholder acceptance.

## Permission matrix

| Role | Records visible | Permitted changes |
|---|---|---|
| STUDENT (legacy APPLICANT) | All program listings; own profile, applications and status messages | Own contact information; create applications; edit own drafts before a final decision; invite references |
| ADVISOR | Assigned programs; applications in those programs; their messages, review progress and letters | Edit assigned programs; communicate application status through messages |
| REVIEWER | Assigned applications and their program information, messages and letters; own review | Submit/update own comments, recommendation and review status before a final decision |
| ADMIN (Graduate College) | All users, programs, applications, review progress, letters, assignments and reports | Account approval/profile/role/support management; create/edit programs; edit application records; manage assignments; update application statuses; record final admission decisions |
| IT | Account IDs, usernames and login/recovery failure counters | Reset lockout counters only |
| REFERENCE | Own account information and the letter submission form | Submit one letter per valid invitation addressed to the account email |

All roles retain their own sign-in, sign-out and existing password-recovery flow. No role may submit a review or letter under another user's identity. An administrator's broad access does not include impersonating a reviewer/reference or editing their submitted text.

## Enforcement

- Controllers reload the account from the database on every request. Roles cached in an authenticated session do not grant authority. Pending, rejected and locked accounts cannot use protected features.
- `AccessControl` restricts both collection queries and direct record access. Knowing a record ID, owning an old application after a role change, or sending a forged role/owner field grants no access.
- Only ADMIN manages assignments. A program can have multiple advisors and an application can have multiple reviewers. Assignments require an approved account with the correct role. Revocation applies to the next request, including existing sessions. Changing an account's role removes its prior assignments.
- `WorkflowService` separates review recommendations, status messages, lifecycle status and final decisions. Reviews cannot update application fields. Student profile edits reject account IDs, role and approval fields.
- CSRF protection applies to all mutation endpoints. The browser only shows relevant controls, but all restrictions are enforced independently by Java.
- Draft edits, reviews and final decisions lock the application row during their transactions so a final decision closes subsequent draft/review changes.
- Letter submission requires an approved REFERENCE account, an unexpired token and a case-insensitive match to the invited email. Token consumption and letter persistence commit together; repeated submissions fail. There is no reference endpoint for browsing applications or other letters.

## Endpoints and UI

- **Assignments** (ADMIN): `GET/POST /api/assignments`. POST fields: `type` (`ADVISOR` or `REVIEWER`), `account_id`, `resource_id` (program/application ID), `assigned` (`true` or `false`).
- **My account** (STUDENT/APPLICANT): `POST /api/me` accepts contact fields only.
- **Programs / Applications**: filtered lists and `GET /api/applications/{id}` enforce the matrix above; existing draft and invitation endpoints enforce student ownership or admin permissions.
- **Review progress / Submit review**: `GET/POST /api/applications/{id}/reviews`.
- **Communicate status**: `POST /api/applications/{id}/messages` (ADMIN or assigned ADVISOR); students can read messages for their applications.
- **Status / final decision**: `POST /api/applications/{id}/status` and `/decision` (ADMIN).
- **Reports**: `GET /api/reports` (ADMIN), counts by program/status/decision.
- **Account support**: `GET /api/support/accounts`, `POST /api/support/accounts/{id}/unlock` (ADMIN/IT). Extra request fields cannot change approval, roles, passwords or profiles.
- **Submit letter**: `POST /api/reference/letters` accepts `token` and `body` (REFERENCE). **Recommendation letters**: `GET /api/applications/{id}/letters` (ADMIN or assigned ADVISOR/REVIEWER).

The new assignment, review and recommendation tables are created on startup without deleting existing data. New registrations explicitly receive STUDENT, including on databases whose old default remains APPLICANT. Existing APPLICANT accounts have the same permissions as STUDENT.

## Assumptions requiring stakeholder confirmation

1. An advisor assignment grants access to all applications in that program, including drafts, full application details, review comments and confidential letters. Advisors may edit existing assigned programs but cannot create programs, alter student drafts, set the lifecycle status or decide admission. They communicate status through messages.
2. Reviewers see their own review only, not peers' comments; advisors/admins see current assigned reviewers' progress. Reviewer recommendations are `RECOMMEND`, `DO_NOT_RECOMMEND`, `DEFER`; review statuses are `IN_PROGRESS` and `COMPLETED` (unstarted assignments display `NOT_STARTED`).
3. ADMIN may set lifecycle status to `IN_PROCESS`, `SUBMITTED` or `IN_REVIEW`. This is an administrative status control; it does not implement student submission validation, document requirements or payment. Final outcomes are `ADMIT`, `DENY`, `DEFER`. All three close draft/review updates; reopening/correcting final decisions is not exposed. Confirm especially whether deferral should be final and whether transitions need additional prerequisites.
4. IT support currently means lockout resets for any account, including admin accounts. IT cannot reset passwords, approve accounts, change roles or access admissions records. Additional support actions require an explicitly agreed permission boundary.
5. References use approved accounts with the invited email and a manually shared invitation token. Letters are plain text, limited to 4,000 characters, and cannot be edited after submission. Applicants cannot read confidential letters or internal reviews. Actual email delivery, attachments, email ownership verification and an invitation-only sign-in experience remain outside this increment.
6. ADMIN alone manages advisor/reviewer assignments. Student self-service profile editing covers contact fields, not username, roles, approval or ownership. Reports currently provide aggregate counts, not exports or a complete reporting suite.

## Verification

`RoleAccessTests` exercises positive and negative HTTP paths for each role, record isolation, forged session roles, legacy APPLICANT support, assignment revocation in an existing login session, final-decision restrictions, profile escalation attempts, restricted IT projections, reference token ownership/expiry/reuse, pending accounts, anonymous requests and CSRF. The existing `AdmissionsTests` remain regression coverage for GDAS-009 and authentication.

## GDAS-026 dashboard extension

STUDENT/APPLICANT accounts have an owner-only dashboard. Existing application read permissions also govern status summaries, information requests and messages. ADMIN and assigned ADVISOR accounts can create and resolve applicant-facing requests; reviewers and applicants can only read them. Internal review/letter restrictions remain unchanged. See APPLICANT_DASHBOARD.md.
