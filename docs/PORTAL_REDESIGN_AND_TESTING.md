# UA-GDAS | Graduate Admissions Portal redesign

## What changed
- A responsive portal layout with consistent typography, University of Arizona-inspired navy/red colors, a navigation bar, content panels, and accessible focus indicators.
- Better mobile navigation with a labeled, keyboard-usable menu button.
- Unified form/card styles for accounts, programs, dashboard, reviews, filtering, reporting, and recommendation workflows.
- Improved graduate program creation/editing: clearer grouping, automatic ID handling, required descriptions/requirements, and decimal fees.
- New applicant draft submission endpoint `POST /api/applications/{id}/submit`, requiring a signed-in applicant who owns the application.
- Server-side required-field checks for submission, email validation, a three-reference minimum, deadline enforcement, and an atomic status transition to `SUBMITTED`.
- A submission confirmation and an applicant-visible status message.

## Run in VS Code (PowerShell)
1. Copy source files into your cloned GitHub repository **on a dedicated feature branch**. Do not replace `.git` or your local `data/` directory.
2. In the project root, set the local bootstrap variable if needed: `$env:GDAS_ADMIN_PASSWORD = Read-Host 'Initial admin password'`.
3. Run `mvn clean verify`.
4. Run `mvn spring-boot:run` and open `http://localhost:8080`.
5. Hard-refresh (Ctrl+Shift+R) to reload the new CSS and JS.

## Manual acceptance checks
- Sign out: verify login, registration, and recovery screens are usable; responsive navigation opens/closes on small screens.
- Admin: approve a student; create a program; edit it; check the name and requirements persist after refresh.
- Student: create an application; save draft; reopen and edit; verify data persists.
- Student: click **Submit application for review** before saving fields: the server should reject missing information.
- Student: supply full name, email, mailing address, phone, previous degree, university, statement, and **three references on separate lines**; save; submit; verify application status is `SUBMITTED` and a status message appears.
- Student: attempt to submit twice; second attempt must be blocked.
- Role security: confirm a second applicant cannot submit someone else's application and admins cannot submit on behalf of applicants through this endpoint.
- Admin/reviewer: verify their existing assigned workflows, filtering, report CSV export, and recommendation invitation workflows still work.

## Important remaining scope
This is a polished course prototype, **not** an official University of Arizona service or FERPA-certified deployment. An end-to-end university deployment would still require an approved visual identity, accessibility and security audits, HTTPS/infrastructure, production authentication, backup/retention policies, real student document handling, compliant payment processing, and confirmed admission business rules. Current submission validation uses selected fields from the existing form and is not an exhaustive SRS-required-document checklist. SMTP delivery depends on environment configuration. Do not use real student data.

## Test status
Static JavaScript parsing was checked with Node.js. The full Maven test suite and browser regression checks must be run on the user's Windows machine; no Maven runtime is available in the packaging environment.
