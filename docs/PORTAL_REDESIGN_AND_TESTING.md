> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# UA-GDAS | Graduate Admissions Portal redesign

## What changed
- A responsive portal layout with consistent typography, University of Arizona-inspired navy/red colors, a navigation bar, content panels, and accessible focus indicators.
- Better mobile navigation with a labeled, keyboard-usable menu button.
- Unified form/card styles for accounts, programs, dashboard, reviews, filtering, reporting, and recommendation workflows.
- Improved graduate program creation/editing: clearer grouping, automatic ID handling, required descriptions/requirements, and decimal fees.
- Program details view with database-backed requirements, deadlines, fees, terms, supplemental questions, and contacts.
- Application start now opens the selected program's form directly; an existing account/program draft is returned for continuation rather than duplicated.
- `POST /api/applications/{id}/submit` accepts current form values, validates them server-side, saves the values, and transitions to `SUBMITTED` in one transaction.
- Required-field summaries, field-level accessible errors, email validation, three references, deadline enforcement, and a server-confirmed submission dialog/receipt.
- Recommender name support uses an additive schema change so existing invitation and letter data is preserved.

## Run in VS Code (PowerShell)
1. Copy source files into your cloned GitHub repository **on a dedicated feature branch**. Do not replace `.git` or your local `data/` directory.
2. In the project root, set the local bootstrap variable if needed: `$env:GDAS_ADMIN_PASSWORD = Read-Host 'Initial admin password'`.
3. Run `mvn clean verify`.
4. Run `mvn spring-boot:run` and open `http://localhost:8080`.
5. Hard-refresh (Ctrl+Shift+R) to reload the new CSS and JS.

## Manual acceptance checks
- Sign out: verify login, registration, and recovery screens are usable; responsive navigation opens/closes on small screens.
- Admin: approve a student; create a program; edit it; check the name and requirements persist after refresh.
- Student: start an application from a program; verify the form opens with the selected program name and `In progress` status. Repeat the action and confirm it continues the existing draft rather than duplicating it.
- Student: save an incomplete draft, reopen it, and verify entered values persist.
- Student: submit without first saving a valid form; verify the server saves current values, records a timestamp, transitions to `SUBMITTED`, and returns a program/application receipt.
- Student: submit with missing or invalid values; verify all errors appear together, invalid fields are associated with their messages, and focus moves to the first invalid field without losing entered values.
- Student: attempt to submit twice; second attempt must be blocked.
- Student: verify submitted and in-review applications remain editable while no final decision exists, and become read-only after a final decision.
- Student and staff: open program details and verify the information matches the program record.
- Staff: verify applicant identity and application metadata on each application card; view confidential recommendations only from an authorized account.
- Role security: confirm a second applicant cannot submit someone else's application and admins cannot submit on behalf of applicants through this endpoint.
- Admin/reviewer: verify their existing assigned workflows, filtering, report CSV export, and recommendation invitation workflows still work.

## Important remaining scope
This is a course prototype, **not** an official University of Arizona service or FERPA-certified deployment. The Block A logo is intentionally not used until written permission and an approved production asset are provided; the official public image is only a preview. An end-to-end university deployment would still require an approved visual identity, accessibility and security audits, HTTPS/infrastructure, production authentication, backup/retention policies, real student document handling, compliant payment processing, and confirmed admission business rules. Required submission checks reflect the existing application requirements encoded in the repository (the seven required values and three references), and should be reconciled with any complete approved SRS. SMTP delivery depends on environment configuration. Do not use real student data.

## Test status
Run `mvn clean verify` with `GDAS_ADMIN_PASSWORD` set to a fictional test-only value. Run the existing browser-behavior checks with `node --test src/test/js/*.test.cjs`. These checks do not replace manual layout and screen-reader testing.

