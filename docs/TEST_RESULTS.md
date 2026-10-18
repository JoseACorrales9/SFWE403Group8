# Verification — version 0.2.0

## Automated Java verification

`mvn verify` on Java 17:

- AdmissionsTests: 9 passed; 0 failures/errors/skips.
- SprintTwoTests: 17 passed; 0 failures/errors/skips.
- UpgradeTests: 1 passed; 0 failures/errors/skips.
- Total: **27 passed**.
- Executable Spring Boot JAR packaging passed.
- Browser JavaScript syntax check passed.

### Covered behaviors

Registration and hashed secrets; pending/approved login; five-failure lockout; successful counter reset; two-answer password recovery; CSRF/anonymous denial; cross-applicant ownership; admin/assigned advisor/read-only reviewer/IT/reference access; stale writes; complete/incomplete submission; rollback of invalid amendments; original submission date preservation; program snapshots/multiple offerings; transcript linkage; PDF/DOCX/basic format/oversize rejection; submitted-document replacement; payment simulation; conditional English/sponsor/funding checklist; invitation hash/expiry/revocation/replay; expiry recheck after login; one-time text/file reference submission; confidentiality; staff-only credential previews; session invalidation; v0.1 file-database upgrade preservation and idempotence.

## Browser-client/live-server integration

The actual app.js was run in a DOM environment against the packaged Java server with real HTTP, session cookies, CSRF tokens and multipart requests. It passed registration, admin approval, student login, repeating education/reference controls, draft save, uploads, simulated fee, submission, staff-only email preview, reference portal/letter submission, applicant confidentiality and post-submission amendment. No client runtime errors were observed in that run.

This DOM check is not a rendered-browser or cross-browser visual test. A Chromium runtime was unavailable in the execution environment. Run the manual browser/layout acceptance checklist on your machine. No coverage percentage, production-security certification or performance target is claimed.

## Test sources

- src/test/java/edu/arizona/gdas/AdmissionsTests.java
- src/test/java/edu/arizona/gdas/SprintTwoTests.java
- src/test/java/edu/arizona/gdas/UpgradeTests.java
- src/test/resources/v01-schema.sql

Tests use isolated in-memory or temporary databases, never the user's persistent data folder. The original project bootstrap password is not reset by tests.
