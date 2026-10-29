# Architecture and working decisions

## Components

Browser HTML/CSS/JavaScript -> Spring MVC REST controllers -> admissions service -> JDBC -> H2 file database. Spring Security protects sessions, CSRF and authenticated API entry. This is one Java process, appropriate for an initial four-person course project.

The relational model uses accounts, programs, applications, messages and invitations. Applications reference an account and a program; messages and invitations reference an application. Draft form fields are temporarily stored as a JSON string. Education, references, documents and configurable answers should become separate validated records as the implementation matures.

## SXFT8-31: scope decision pending team/instructor review

Implement graduate admissions. The ConOps project overview and sections 9.1–9.6 describe that system; scholarship references occur in several requirement labels/text. The board also contains separate scholarship issues SXFT8-64 through SXFT8-67. Those issues are not implemented here and are not silently removed. Ask the instructor to confirm whether they are change requests or copied wording before closing SXFT8-31. No external UA systems are accessed.

## SXFT8-32: proposed normalized states

Application status: IN_PROCESS -> SUBMITTED -> IN_REVIEW. Decision is a separate field: UNDECIDED, RECOMMEND, DENY, DEFER, INTENT_TO_MATRICULATE. These proposed values need team agreement. The current code creates IN_PROCESS/UNDECIDED drafts only. Submission, review and decision transitions are not implemented. Application edits are blocked if the decision is no longer UNDECIDED; the team must resolve how deferral affects continued editing before implementing decisions.

## Authorization

Accounts default to APPLICANT and pending approval. ADMIN can approve users, maintain programs and read/edit all drafts. APPLICANT can browse programs and read/edit its own drafts. Other role names are reserved; advisor program assignments and reviewer workflows are not implemented. API checks reload approval and role data from the database each time, so a revoked account loses API access even with an existing session. Self-demotion/self-disabling by the logged-in administrator is blocked.

Login is locked after five incorrect attempts. Admin can unlock. Recovery requires both original answers and locks recovery after five failures. The current synchronized counters assume a single running Java instance. Distributed deployment needs database-level concurrency protection. Password reset does not revoke all existing sessions yet; add session invalidation before multi-user deployment.

## Invitation increment

A 256-bit random credential is shown once, stored only as a SHA-256 hash with seven-day expiry and an unused flag. No external messages are sent. Recipient redemption, expiry enforcement at redemption, one-use consumption, recommender login and letter upload remain outstanding; token issuance alone does not complete SXFT8-41.

## Database evolution

GDAS-009 adds the `account_reviews` table without altering existing account records. Each review references the target and administrator accounts and stores APPROVE or REJECT with a database timestamp. The API derives APPROVED from the existing access flag, REJECTED from the latest rejection when access is disabled, and PENDING otherwise. No historical decisions are invented for existing accounts. Review operations lock the target account and save its access flag and audit entry in one transaction; the existing profile-edit route uses the same review logic. History has an administrator-only read endpoint and no update/delete endpoint.

H2 avoids a separate local server. Schema creation uses CREATE TABLE IF NOT EXISTS, not a migration system. Add Flyway or Liquibase before changing existing tables. PostgreSQL can be adopted later with explicit migrations and compatibility tests; changing a connection string alone is not a verified migration.
