> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# Architecture and working decisions

## Components

Browser HTML/CSS/JavaScript -> Spring MVC REST controllers -> admissions service -> JDBC -> H2 file database. Spring Security protects sessions, CSRF and authenticated API entry. This is one Java process, appropriate for an initial four-person course project.

The relational model uses accounts, programs, applications, messages and invitations. Applications reference an account and a program; messages and invitations reference an application. Draft form fields are temporarily stored as a JSON string. Education, references, documents and configurable answers should become separate validated records as the implementation matures.

## SXFT8-31: scope decision pending team/instructor review

Implement graduate admissions. The ConOps project overview and sections 9.1–9.6 describe that system; scholarship references occur in several requirement labels/text. The board also contains separate scholarship issues SXFT8-64 through SXFT8-67. Those issues are not implemented here and are not silently removed. Ask the instructor to confirm whether they are change requests or copied wording before closing SXFT8-31. No external UA systems are accessed.

## SXFT8-32: proposed normalized states

Applications begin IN_PROCESS/UNDECIDED. GDAS-013 adds ADMIN status controls for IN_PROCESS, SUBMITTED and IN_REVIEW, plus final decisions ADMIT, DENY and DEFER. Reviewer recommendations remain separate from admission decisions. Final decisions close draft/review updates. This proposed vocabulary and deferral behavior require stakeholder confirmation; see RBAC.md. Atomic student submission, expanded validation and application supporting-document APIs are implemented; payment policy and lifecycle transition alignment remain outstanding. See BACKEND_INCREMENT_1.md.

## Authorization

New accounts receive STUDENT and remain pending approval; legacy APPLICANT accounts retain equivalent permissions. AccessControl enforces roles, ownership and database-backed program/application assignments. WorkflowService separates student edits, advisor messages, reviewer submissions and ADMIN decisions. IT is limited to lockout support; REFERENCE is limited to authorized letter submission. API checks reload approval and role data from the database each time, so revocations apply to existing sessions. Self-demotion/self-disabling by administrators is blocked. See RBAC.md for the full proposed permission matrix and assumptions.

Login is locked after five incorrect attempts. Admin can unlock. Recovery requires both original answers and locks recovery after five failures. The current synchronized counters assume a single running Java instance. Distributed deployment needs database-level concurrency protection. Password reset does not revoke all existing sessions yet; add session invalidation before multi-user deployment.

## Invitation increment

GDAS-027 lets assigned advisors and ADMIN issue a unique REFERENCE login and 256-bit random authorization code for one application. The code has a BCrypt login hash and SHA-256 invitation hash; plaintext is not persisted. Expiry is capped at seven days and the recommendation deadline. The login opens only the letter workflow; sessions bind to the current invitation hash so resend, expiry and consumption remove access. Legacy email-matched token submission remains supported for older invitations.

RecommendationInvitationService commits credentials and a PENDING attempt before InvitationMailer contacts SMTP. Failed delivery never restores old credentials. Delivery history records PREVIEW (no send), SMTP_ACCEPTED or FAILED; interrupted attempts can remain PENDING with an unconfirmed outcome. SMTP is configurable; local preview is the default. Recommendation-letter file upload now supports PDF, DOC and DOCX files up to 10 MB, with application-scoped downloads for authorized staff. Inbox delivery/bounce tracking and separate email verification are not implemented. See RECOMMENDATION_INVITATIONS.md.

## Database evolution

GDAS-027 adds recommendation_invitation_details (scoped account, issuer, request and deadline) and invitation_deliveries (attempt, requesting staff, status and timestamps) using CREATE TABLE IF NOT EXISTS. Existing account and invitation records remain intact; issuing a replacement for an unused legacy invitation expires that old token. No plaintext authorization codes or email bodies are stored in delivery records.

GDAS-026 adds application_requests for dated applicant-facing information requests and their staff resolution history. ApplicantDashboardService uses explicit projections for the owner-only dashboard and authorized status summaries. It does not query internal application_reviews or recommendation_letters. ApplicationTerminology supplies the existing canonical state/decision codes and labels for validation and display; see APPLICANT_DASHBOARD.md.

GDAS-013 adds program_advisors, application_reviewers, application_reviews and recommendation_letters using CREATE TABLE IF NOT EXISTS. Registration explicitly supplies STUDENT so existing databases need no default-column migration. Existing APPLICANT accounts remain supported.

GDAS-009 adds the `account_reviews` table without altering existing account records. Each review references the target and administrator accounts and stores APPROVE or REJECT with a database timestamp. The API derives APPROVED from the existing access flag, REJECTED from the latest rejection when access is disabled, and PENDING otherwise. No historical decisions are invented for existing accounts. Review operations lock the target account and save its access flag and audit entry in one transaction; the existing profile-edit route uses the same review logic. History has an administrator-only read endpoint and no update/delete endpoint.

H2 avoids a separate local server. Schema creation uses CREATE TABLE IF NOT EXISTS, not a migration system. Add Flyway or Liquibase before changing existing tables. PostgreSQL can be adopted later with explicit migrations and compatibility tests; changing a connection string alone is not a verified migration.

