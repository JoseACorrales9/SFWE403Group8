# Verification — assigned-task correction package

Executed October 28, 2026 (America/Phoenix). Source: the supplied Drive snapshot, with provenance and SHA-256 hashes in verification/source-manifest.json. Google Drive and Jira were not changed.

## Results

| Check | Result | Evidence |
|---|---|---|
| Unchanged source regression suite | 9 tests passed; 0 failures/errors/skips | Original AdmissionsTests, run before patching |
| Corrected Java/Maven suite | 55 tests passed; 0 failures/errors/skips | verification/maven-summary.txt and four per-class reports |
| Program validation and permissions | 38 passing test invocations | ProgramTests (includes 23 invalid-input variants and 5 unauthorized-role cases) |
| Existing account/application regression plus demo opt-in | 10 passing tests | AdmissionsTests |
| Fresh/existing database migrations and repeat execution | 3 passing tests | MigrationTests |
| Representative fixture integrity and idempotence | 4 passing tests | EmulatedDataTests |
| Browser acceptance | UI-01 through UI-07 passed; no uncaught page errors | verification/browser-results.json; scripts/browser-acceptance.cjs |
| Real process stop/start on file-backed H2 | HTTP-01, HTTP-02 passed | verification/http-restart-results.json; scripts/http-restart-check.py |
| JavaScript syntax | app.js and browser-acceptance.cjs passed node --check | Executed against final files |
| JAR packaging | Passed | Final JAR hash recorded in HTTP evidence |
| Desktop/mobile layout inspection | No overlap or horizontal overflow found in the exercised form | Chromium 1280×900 and 390×844 viewports, inspected locally |
| Patch application | git apply --check and byte comparison passed against downloaded source | verification/patch-check.txt (included in handoff root) |

## Browser scenario details

- UI-01: admin creates a Doctorate program, two offerings and decimal fee; all five default supplemental prompts are present; other-specific-requirements markup stays literal and does not execute.
- UI-02: reopen/edit preserves fee and both offerings; changing other requirements persists.
- UI-03: missing required fields, negative fee and excessive decimal precision fail native validation; duplicate offering is rejected by the server without saving; Cancel creates no record.
- UI-04: authorized advisor sees only delegated Engineering creation, can edit the created program, and cannot create in another college; unassigned advisor sees no create/edit controls.
- UI-05: administrator grants/revokes creation colleges and existing-program assignments through the browser; the advisor's subsequent permissions reflect both actions.
- UI-06: applicant sees no program-management controls and can select/save Online / Spring 2031 when starting a draft.
- UI-07: desktop/mobile layout and input focus; the 390px viewport has no horizontal overflow. This is not a complete assistive-technology audit.

HTTP-01 compares all stored program fields, fee and both offering pairs before and after a full JVM restart. HTTP-02 verifies unchanged account/program/application counts after the demo profile restarts. The final test database has eight programs and eight applications because the checks add test records to the initial five-program/seven-application dataset; the 16-account fixture count is unchanged. These are disposable isolated databases, never the user's existing data/ files.

## Environment and limits

Linux; OpenJDK 17.0.20; Maven 3.9.9; Spring Boot 3.5.16; Flyway 11.7.2; H2 2.3.232; Playwright-controlled headless Chromium 138.0.7204.0. The standard Chromium download was unavailable in this runtime, so an isolated Chromium package was used for execution. That verification-only package is not a project dependency or included in the patch. Browser scripts can use a normal Playwright Chromium installation on the team's machine.

The Java suite was run after the fixture/schema/server changes. The final packaged JAR and browser/HTTP checks also include the explicit form-label fixes. No coverage percentage is claimed. Scenario counts are not requirements-completion percentages.

Not executed: Windows/macOS builds, Safari/Firefox, physical phones/tablets, a screen-reader audit, concurrent-user/load tests, real email, real university systems, payments, document uploads, review/decision transitions, full reporting, and production security/compliance assessment. Remaining acceptance is listed in SXFT8-16-ACCEPTANCE.md and SXFT8-37-TRACEABILITY.md. Seeded status/decision values are not evidence that those transitions work. Scope approval under SXFT8-31 remains pending.
