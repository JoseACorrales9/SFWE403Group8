# Architecture and working decisions

## Components

Browser HTML/CSS/JavaScript -> Spring MVC REST controllers -> admissions service -> JDBC -> H2 file database. Spring Security protects sessions, CSRF and authenticated API entry. This is one Java process, appropriate for an initial four-person course project.

The relational model uses accounts, programs, applications, messages and invitations. Applications reference an account and a program; messages and invitations reference an application. Draft form fields are temporarily stored as a JSON string. Education, references, documents and configurable answers should become separate validated records as the implementation matures.

## SXFT8-31: scope decision pending team/instructor review

Implement graduate admissions. The ConOps project overview and sections 9.1–9.6 describe that system; scholarship references occur in several requirement labels/text. The board also contains separate scholarship issues SXFT8-64 through SXFT8-67. Those issues are not implemented here and are not silently removed. See SXFT8-31-SCOPE-DECISION.md for proposed requirement-by-requirement corrections and the pending approval record. Ask the instructor to confirm whether they are change requests or copied wording before closing SXFT8-31. No external UA systems are accessed.

## SXFT8-32: proposed normalized states

Application status: IN_PROCESS -> SUBMITTED -> IN_REVIEW. Decision is a separate field: UNDECIDED, RECOMMEND, DENY, DEFER, INTENT_TO_MATRICULATE. These proposed values need team agreement. The current code creates IN_PROCESS/UNDECIDED drafts only. Submission, review and decision transitions are not implemented. Application edits are blocked if the decision is no longer UNDECIDED; the team must resolve how deferral affects continued editing before implementing decisions.

## Authorization

Accounts default to APPLICANT and pending approval. ADMIN can approve users, maintain programs and read/edit all drafts. APPLICANT can browse programs and read/edit its own drafts. ADVISOR creation requires an administrator-maintained college grant; existing-program editing requires a program assignment. New programs created by an advisor receive that assignment automatically. Role demotion clears grants. Reviewer application access and other role-specific workflows remain unimplemented. API checks reload approval and role data from the database each time, so a revoked account loses API access even with an existing session. Self-demotion/self-disabling by the logged-in administrator is blocked.

Login is locked after five incorrect attempts. Admin can unlock. Recovery requires both original answers and locks recovery after five failures. The current synchronized counters assume a single running Java instance. Distributed deployment needs database-level concurrency protection. Password reset does not revoke all existing sessions yet; add session invalidation before multi-user deployment.

## Invitation increment

A 256-bit random credential is shown once, stored only as a SHA-256 hash with seven-day expiry and an unused flag. No external messages are sent. Recipient redemption, expiry enforcement at redemption, one-use consumption, recommender login and letter upload remain outstanding; token issuance alone does not complete SXFT8-41.

## Database evolution

H2 avoids a separate local server. Flyway now owns schema initialization: V1 preserves the original schema, and V2 adds other requirements, normalized offering pairs, advisor grants and fixture-only university data tables. The root schema.sql is a frozen v0.1 reference and is not executed. Existing v0.1 databases require a stopped-file backup and explicit one-time GDAS_BASELINE_V1=true; fresh databases migrate automatically. See DATABASE_UPGRADE.md. Migration tests check original account/application preservation and repeat execution. PostgreSQL can be adopted later with explicit migrations and compatibility tests; changing a connection string alone is not a verified migration.

## Emulated university sources

The opt-in demo profile uses a separate H2 file and a versioned JSON fixture. Application lifecycle snapshots, evaluator assignments and an accepted-student record represent the three sources named in ConOps 7.5. The fixture tables grant no permissions and do not implement review, acceptance or registrar transitions. See SXFT8-36-EMULATED-DATA.md.

## Program offerings

program_offerings stores (program_id, campus, term) pairs. Legacy programs.campus/term mirror the first configured pair for v0.1 clients. Applications now reference their selected pair by a foreign key. A used offering cannot be removed. Fee/deadline are still shared at program level; per-offering fees/deadlines and application requirement snapshots are separate future design work.
