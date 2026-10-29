# GDAS-026 verification (2026-10-28)

- Windows PowerShell, JDK 24 with Java 17 release target, Maven 3.9.11.
- `mvn verify`: passed; 34 tests, 0 failures, 0 errors, 0 skipped; executable JAR packaged.
- Seven new ApplicantDashboardTests verify the four acceptance criteria, canonical status refresh, information request lifecycle, ownership/assignment enforcement, deadline boundaries, privacy across applicant read routes, invalid inputs and CSRF. Existing approval/RBAC tests pass.
- `node --test src/test/js/dashboard.test.cjs`: 5 passed; student/legacy landing page, empty and final states, deadline rendering, message ordering/escaping, staff request creation/resolution.
- JavaScript syntax and `git diff --check`: passed.
- UI tests use a simulated DOM. Full browser rendering and end-to-end browser interaction were not manually verified.
- The existing GDAS-013 status vocabulary is preserved; stakeholder-confirmation notes and information-request assumptions are in APPLICANT_DASHBOARD.md.

# GDAS-013 verification (2026-10-28)

- Windows PowerShell, JDK 24 with Java 17 release target, Maven 3.9.11.
- `mvn verify`: passed; 27 tests, 0 failures, 0 errors, 0 skipped; executable JAR packaged.
- The 11 RoleAccessTests cover every role, ownership and assignment boundaries, current-session revocation, reviewer/final-decision separation, profile escalation attempts, support-data restrictions, letter recipient/expiry/reuse, pending-account enforcement and CSRF. The 16 AdmissionsTests preserve GDAS-009 regression coverage.
- JavaScript syntax, whitespace checks and Node-based UI smoke checks passed for all six roles plus the legacy APPLICANT value. The smoke checks exercised role navigation, application controls and the new screens using a simulated DOM. Full browser rendering and end-to-end browser interaction were not manually verified.
- Stakeholder confirmation remains necessary for the proposed policies documented in RBAC.md.

# GDAS-009 verification (2026-10-28)

- Windows PowerShell, JDK 24 compiling with Java 17 release target, Maven 3.9.11.
- `mvn verify`: passed; 16 tests, 0 failures, 0 errors, 0 skipped; executable JAR packaged.
- `node --check src/main/resources/static/app.js`: passed.
- `git diff --check`: passed.
- Integration coverage includes pending/rejected access restrictions, all non-admin roles denied review access, CSRF enforcement, approval followed by actual login, decision history, duplicate decisions, self-rejection protection, session access after rejection, and rollback of approval/history on a failed profile edit.
- Browser interaction and rendering were not manually verified for this increment. Existing decisions predating the audit table are not backfilled.

# Previous verification for version 0.1

- Java 17 compilation: passed.
- Maven test: 9 tests, 0 failures, 0 errors, 0 skipped.
- Executable Spring Boot JAR packaging: passed.
- JavaScript syntax (`node --check`): passed.
- Packaged server HTTP smoke check: home page and CSRF endpoint passed.

Automated coverage is scoped to the tests described in SPRINT_STATUS.md. No coverage percentage is claimed. Full browser interaction, cross-browser rendering and real email delivery have not been verified. Windows setup commands are provided but were not executed in this Linux environment.
