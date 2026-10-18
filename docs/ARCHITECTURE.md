# Architecture and decisions — v0.2.0

## Runtime and persistence

Browser HTML/CSS/JavaScript → Spring MVC → Java services → JDBC → H2 file database. One Java process serves the UI/API and maintains sessions. Local-only deployment is intentional. Application and reference uploads are database BLOBs; copying the stopped `data` folder backs up their contents along with account/application data.

Tables: accounts, programs, program_offerings, program_advisors, applications, education, applicant_references, documents, invitations, reference_letters, messages and application_reviewers. Personal/supplemental fields remain JSON in applications.details; repeating education/references and documents are relational. Generated IDs are requested explicitly from JDBC.

## Compatible upgrade

schema.sql first creates the original tables if absent, then applies repeatable additive changes. DataUpgrade adds missing program offerings and snapshots for old drafts. It does not discard old JSON. The original v0.1 schema is retained as a test fixture; UpgradeTests creates a file database from it, upgrades twice, verifies unchanged hashes/notes and opens the upgraded draft. This is a version-specific upgrade, not a general-purpose migration framework. Introduce a tracked migration tool before adding more releases/schema changes.

## Scope and vocabulary

The implementation follows the graduate-admissions ConOps/SRS sections 9.1–9.4. Scholarship wording and separate SXFT8-64–67 remain a team/instructor scope decision; they are not silently implemented or removed.

Implemented statuses: IN_PROCESS and SUBMITTED. IN_REVIEW is reserved for the later reviewer workflow. Decisions are separate; the initial value is UNDECIDED. All application mutations check for UNDECIDED. Later decisions/transitions and the editing treatment of deferrals require team agreement. Do not mark the state-normalization/scope-decision tasks approved merely because code exists.

## Permissions

| Actor | Account administration | Programs | Application records | Recommendation letters |
|---|---|---|---|---|
| Anonymous | Register/recover only | No access | No access | Invitation portal only after verifying its login/code |
| APPLICANT | No administration | Browse | Create/read/edit own applications | Receipt status only; cannot read letters or invitation codes |
| ADMIN | Approve, edit, roles, reset/unlock | Create/edit all; assign advisors | Read/edit all | Read submitted letters; one-time simulated-email preview |
| ADVISOR | No account administration | Create (self-assigned), edit assigned programs | Read/edit assigned-program applications | Read letters/preview email for assigned programs |
| REVIEWER | No account administration | Browse | Read only specifically assigned applications | Read letters only for assigned applications |
| IT / REFERENCE account | No applicant-data access | Browse | No access | No access through normal account |

Actual reviewer assignment/UI and IT account-maintenance capabilities will be refined with later stories. All API decisions reload account approval and role. Revoked program access is checked against current assignments. Password/role/approval changes invalidate tracked local sessions. Counters/session tracking/mail preview are single-instance mechanisms; distributed deployment is outside this version.

## Application consistency

- A program snapshot fixes its name, requirements, questions, fee, deadline and offered campus/term combinations when the application is created. Later program edits apply to future applications.
- Saves/uploads/payments/invitations/submissions lock the application row and require its current version. Stale writes return 409. Versions increase on successful changes.
- Repeating records retain their IDs, allowing transcripts and reference invitations to remain attached. Removing an education row also removes its transcript; the browser asks before removal. A reference with a received letter cannot be removed or have its email replaced.
- Saving a draft allows missing fields. Submitting validates personal fields, education/transcripts, three distinct complete references, CV, statement, conditional supplemental/English fields, offered campus/term and simulated fee payment. Typed fields also receive date/email/range checks during save.
- Submitted applications stay SUBMITTED on amendments; the original submitted_at is retained. Incomplete amendments roll back. Uploads can replace submitted required documents; deletion is draft-only.
- The prototype uses a 0–4 GPA scale; future normalization for other scales should be agreed with the instructor.

## Confidential invitations

A random 256-bit authorization code and UUID login identify one invitation with a seven-day expiry. The database stores only its code hash. Applicant requests never return credentials. Local simulated-mail previews are stored temporarily in memory and are accessible once to an authorized administrator or assigned advisor. Restarting clears these previews; reissue to obtain a new credential.

The portal stores the verified invitation ID in its session and rotates the session ID. Submission rechecks expiry/revocation/use/final decision, locks the application and invitation in a consistent order, stores one letter, and consumes the credential transactionally. Reference sessions cannot read applications/documents. Applicants cannot call the letters API or simulated-mail preview API. Only a receipt message/status is visible to them.

## Files and operations

Files are limited to 10 MB, accepted as PDF/DOC/DOCX only, with extension/basic-signature checks and DOCX archive expansion/entry limits. Database downloads always use Content-Disposition attachment. There is no antivirus scanning, content sanitization or full PDF/Word parse. Avoid real student information in this course demonstration.

Real SMTP, payments, university integrations, production TLS/encryption, scalable session/rate-limit infrastructure, reviewer scoring, decisions and reports are not implemented here. Cross-browser and human acceptance checks remain in DEMO_CHECKLIST.md.
