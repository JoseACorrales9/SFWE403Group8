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
