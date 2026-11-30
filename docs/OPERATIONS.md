# Running and administering UA-GDAS

This is a course prototype. Use fictional applicants. Payment records and Registrar events are simulations. Physical letters must actually be printed and mailed by staff; clicking a tracking button records their assertion, not postal delivery.

## Local launch

Install Java 17 or later. UI development checks additionally use Node 24 or later. Unzip the project to a writable directory. Run `./launch.sh` on macOS/Linux or `powershell -ExecutionPolicy Bypass -File .\launch.ps1` on Windows. The first run prompts for a password of at least 12 characters. Open http://localhost:8080 and sign in as `admin` with that password. Setting `GDAS_ADMIN_PASSWORD` before launch is also supported. Existing databases retain their administrator password; changing the environment variable does not reset it. Stop with Ctrl+C. A restart retains accounts, uploads and workflow state in `data/admissions.mv.db`.

To rebuild from source: `mvn clean verify`. Run JavaScript checks using `npm ci` then `npm test` and `npm run test:dom`. The included JAR was built from the included source. Maven needs a complete JDK, not a JRE alone.

## HTTPS deployment profile

The default binds only to loopback. For a managed deployment supply `GDAS_TLS_KEYSTORE` (a `file:/absolute/path/site.p12` URI), `GDAS_TLS_KEYSTORE_PASSWORD`, `GDAS_PUBLIC_BASE_URL` (the external HTTPS origin), and `GDAS_DB_PASSWORD`, then pass `--spring.profiles.active=production`. Certificates and keys are provided by the deployment owner. The profile enables TLS and secure cookies. Keep private keys and environment files outside the web/source directories. Do not commit them.

The default production database uses H2 AES encryption at `./data/admissions-encrypted`. H2 requires `GDAS_DB_PASSWORD` in the form `fileEncryptionPassword databaseUserPassword`, with one separating space. Set a strong value for both. This creates a **new** encrypted database. To migrate existing data, export from the original and restore into an encrypted database using H2 tools while the app is stopped; do not just rename the file or point an encrypted URL at an unencrypted database. `GDAS_DB_URL` may select another supported H2 file URL. Back up and verify a restore before migration.

SMTP: set `GDAS_MAIL_MODE=smtp`, `GDAS_MAIL_FROM`, `GDAS_SMTP_HOST`, `GDAS_SMTP_PORT`, `GDAS_SMTP_USERNAME`, `GDAS_SMTP_PASSWORD`; STARTTLS is required by default. `PREVIEW` means no email was sent. `SMTP_ACCEPTED` means only that a mail server accepted it; it does not prove inbox delivery. Initial demo runs stay in preview mode. Failed or pending outbox messages may be retried by an authorized advisor/admin from Admission and payment. A pending message after a crash must be reviewed before retry: the server may have accepted it before the status was persisted, so retry can duplicate mail. Recommendation invitations retain their existing separate delivery history.

## Database administration and backup

An administrator with operating system access can inspect the database offline using the H2 Shell or H2 Console from the H2 version in `pom.xml`'s resolved dependencies (currently 2.3.232). Stop UA-GDAS first. Run `java -cp /path/to/h2-2.3.232.jar org.h2.tools.Shell`, enter the same JDBC URL and `sa` username, and provide the password at its prompt. This avoids publishing a database administration endpoint. Only designated administrators should have OS/database access.

For a consistent simple backup: stop the app, copy the `data` directory into an encrypted, access-controlled backup location, then restart. Keep backups outside the project archive and source control. To test a restore, stop the app, restore the copy into a separate directory, launch with its own `spring.datasource.url` and port, and check a known fictional account/application and supporting document. Never copy an open H2 database file as a backup. An administrator may also use H2's `BACKUP TO` SQL command with the application stopped and database opened by H2 tools. Protect encryption keys separately from backups.

## Privacy and retention procedure

Restrict accounts to assigned duties; review staff assignments and retire unused accounts. Retirement disables access and preserves linked admissions/audit records. IT may manage ordinary accounts and lockouts; only College administrators set user types or manage privileged accounts. Recommendation letters, internal reviews, staff conversations and notification previews must not be shared with applicants. Restrict the database directory and backup directory to the service user and designated administrators. On macOS/Linux use an owner-only directory (`chmod 700 data`); on Windows restrict the folder ACL to the service identity and administrators.

This prototype intentionally performs no destructive retention purge. Before any real deployment the university must approve retention periods, legal holds, deletion procedures, incident response, access auditing, third-party processing and backup policies. Implement the approved purge process against active and backup copies together. No FERPA certification or production readiness is asserted by this build.

## Workflow and support

1. Administrator approves accounts, assigns ADVISOR/REVIEWER roles and program/application assignments, and configures program tuition.
2. Applicant selects a program, saves personal/education/reference details and supplemental answers, uploads files, associates transcripts with education records, and records a simulated fee. Submission validates required information and files. Fee recording is tracked separately and does not gate submission because the specification does not define a mandatory payment gate.
3. Advisor corrects assigned applications, sends applicant email/portal requests and recommendation invitations, and starts review with a due date. Outstanding review reminders are manual, limited to incomplete reviews due within seven days or overdue, with a 24-hour cooldown.
4. Reviewers submit private comments and recommendations. `DO_NOT_RECOMMEND` is the negative reviewer rating (the PDF's Deny); it never directly changes a College decision. Reviewers/advisors can exchange private messages.
5. Advisor submits a department RECOMMEND/DENY/DEFER recommendation. An administrator then records College ADMIT/DENY/DEFER. ADMIT/DENY generate an immutable formal letter snapshot and email. DEFER sends a status email. Print the letter and record printing/mailing.
6. Admitted applicant explicitly accepts. The transaction creates intent, admitted-student record and simulated Registrar event exactly once. A missing NetID is represented as a clearly marked synthetic `gdas<account id>` identifier in the admitted record, not a real UA-issued identity. Program tuition must be configured first.
7. Admin/advisor use full or tailored reports, CSV, filters and graphical analysis. Advanced filters accept fields such as `citizenship__eq`, `education.gpa__gte`, `details.custom_field__contains`, `answers.question_id__eq`. Nested arrays match if any member matches. Unknown unqualified fields are rejected; explicit details paths query arbitrary submitted fields. CSV exports neutralize spreadsheet formulas and serialize nested records as JSON cells.
8. All authenticated roles can open Help and support and submit tickets. IT/admin respond there. A user locked out of sign-in contacts the course administrator through the team's existing channel for approval/unlock; this portal cannot send pre-login support tickets.

SMTP delivery, real certificates, device/browser compatibility beyond the included checks, university policies, and operational scale remain deployment acceptance activities.
