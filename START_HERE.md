# Start here

1. Extract the entire ZIP to a writable folder. Java 17 or later is required.
2. Windows: open PowerShell in that folder and run `powershell -ExecutionPolicy Bypass -File .\launch.ps1`. macOS/Linux: open Terminal there and run `./launch.sh`.
3. First run asks you to choose an administrator password (12+ characters). Visit http://localhost:8080 and sign in with username `admin`.
4. Create applicant and staff accounts from Create account. As admin, open Users to approve them and assign staff roles. Open Assignments to assign advisors to programs and reviewers to applications.
5. Programs → Tuition and requirements: configure resident/nonresident tuition before processing an accepted offer. Sample programs are fictional.
6. Applicant: Programs → Apply, complete and save fields, upload transcript/CV, and submit. Admission and payment records simulated fees and transcript links. Save education changes before linking files; changing education clears prior links. Multiple education records each require a transcript link.
7. Advisor: Applications → Admission and payment → review deadline/readiness, reminders and department decision. Private conversation keeps internal correspondence away from applicants. Emails use preview mode by default; delivery histories identify unsent previews.
8. Administrator: Applications → Status / final decision, after a department recommendation. Admission and payment → View and print official letter, then record physical printing/mailing.
9. Applicant: open an admitted application's Admission and payment, explicitly agree and accept. Intent to Matriculate, an admitted-student record and simulated Registrar event are created atomically, once.
10. Admin/advisor: Reports offers full and tailored CSV/online reports; Analytics shows graphical comparisons. Help and support provides instructions and tickets.
11. Scholarships: Assign `SPONSOR` or `DONOR` roles in Users for external sponsors; sponsors and staff create scholarships with amount/disbursement/selection details, staff customize online scholarship forms, manage offerings by award year, send cycle dates, applicant notifications, and post-award reports to current/prospective sponsors, assign designated review panels to evaluate applicants and record final award selections, and generate JSON/CSV fund disbursement reports once recipients are selected; all non-invitation users can search scholarships and applicants apply online under Scholarships.

The included JAR can also run directly: `java -jar target/ua-gdas-0.1.0.jar` (set `GDAS_ADMIN_PASSWORD` for a new database). To rebuild: `mvn clean verify`.

Keep a backup of existing `data/` before updating. Do not replace a live database with sample data. Never commit database files or environment credentials. This ZIP contains no user database or live credentials.

Read [docs/OPERATIONS.md](docs/OPERATIONS.md) for HTTPS, SMTP, database access, backup and privacy procedures. Read [docs/IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md) for scope conflicts and acceptance limits.
