# UA-GDAS graduate admissions project

## Launch

Install Java 17 or later, extract the ZIP, and run:

- Windows: `powershell -ExecutionPolicy Bypass -File .\launch.ps1`
- macOS/Linux: `./launch.sh`

Choose the first administrator password when prompted. Open http://localhost:8080 and sign in as `admin`. The `target/ua-gdas-0.1.0.jar` is included. Existing data in `data/` persists across restarts; use a backup when replacing an older project. First-run `GDAS_ADMIN_PASSWORD` never resets an existing password.

## Capabilities

- Applicant registration, administrator/IT approval, recovery, lockouts, contact/NetID updates and account retirement.
- Authenticated program catalog; administrator/advisor program creation, assigned advisor edits, tuition, document requirements and typed/conditional questions.
- Structured applicant personal/education/reference details, supporting files, per-education transcript associations, draft edits, validated submission and immutable campus/term selections.
- Explicit simulated payment records and staff fee waivers. Payment recording does not collect money or bank/card details.
- Assigned reviewer access, confidential reviews, private staff conversations, applicant portal/email correspondence and clarification requests.
- Review deadlines, ready-for-review emails, progress monitoring and manual reminders with completion checks/cooldown.
- Department recommendation and separate College decision; official acceptance/rejection letters, email outbox, printable hard copy and print/mail tracking.
- Applicant acceptance / Intent to Matriculate, idempotent admitted-student records and simulated Registrar events.
- Scoped administrator/advisor reports in JSON/CSV, selectable fields, nested/typed application filters and graphical comparisons.
- Help and support tickets, deployment HTTPS profile, database/backup/retention administration guidance and regression checks.
- Engineering scholarships: donor/sponsor creation (`SPONSOR`/`DONOR`), annual scholarship management (`award_year`, award capacities, statuses), scholarship search, College of Engineering online form customization, online scholarship application/award workflows, durable communications to current/prospective sponsors (academic year dates, applicant notifications, and post-award reports), designated review panels with final award selection, and JSON/CSV fund disbursement reports with disbursement status tracking (requirements 8.1.1–8.1.1.2, 8.3.1, 8.4.2, 8.5.6, and 8.6.1).

Use fictional information. This is not an official university system. Real SMTP delivery, physical mailing and university compliance remain operational responsibilities. Remaining section 8 clauses (automatic eligibility matching and live financial aid integration) require instructor disposition.

## Build and checks

A complete JDK 17+ and Maven are needed to build: `mvn clean verify`. Bootstrap credentials for tests are fictional and supplied by test configuration. UI checks use Node 24+: `npm ci`, `npm test`, and `npm run test:dom`.

The optional live HTTP/DOM workflow check is `node src/test/dom/live-workflow.cjs` against a fresh preview-only test server at `http://127.0.0.1:18081`. Set `GDAS_TEST_URL` and `GDAS_TEST_ADMIN_PASSWORD` as needed. It creates fictional records, so do not target a real database. A Playwright browser workflow is also included under `src/test/browser`; it requires a real installed Chromium executable and Playwright. It was not visually verified in the delivery environment because the browser executable was unavailable.

## Current documentation

- [START_HERE.md](START_HERE.md): quick setup and workflow.
- [docs/IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md): requirement mapping, decisions and limits.
- [docs/LIFECYCLE_API.md](docs/LIFECYCLE_API.md): new API routes and data contracts.
- [docs/OPERATIONS.md](docs/OPERATIONS.md): deployment, email, database, backups, privacy and user guidance.
- [docs/DELIVERY_TEST_RESULTS.md](docs/DELIVERY_TEST_RESULTS.md): final verification evidence.
- [docs/BACKEND_TRACKER.md](docs/BACKEND_TRACKER.md): updated backend work status.

Earlier audit and sprint documents remain as historical snapshots; use the documents above for this delivery's state.
