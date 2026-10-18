# UA-GDAS — Sprint 2 implementation (v0.2.0)

Java 17 + Spring Boot + browser HTML/CSS/JavaScript + a persistent H2 relational database. Open this project folder (the one containing `pom.xml`) in your editor. No Node.js, separate database server, Live Server extension, or external UA connection is needed.

## Upgrade your working version first

Your accounts and drafts are in the old project's `data` folder, not in the Java source files.

1. Stop the old server with **Ctrl+C** before copying anything.
2. Make a backup copy of the old project's entire `data` folder. Keep that backup outside the new project.
3. Extract the new ZIP to a NEW location and open its `ua-gdas` folder.
4. COPY the old `data` folder into this new `ua-gdas` folder, beside `pom.xml`. Do not overwrite an existing database in the new folder; use a freshly extracted folder.
5. From the NEW project directory, run the commands below. Keep any existing `GDAS_DB_PASSWORD` value unchanged if you configured one.
6. Sign in using your EXISTING admin/student credentials. The upgrade is automatic. Hard-refresh the browser (**Ctrl+Shift+R** on Windows, **Cmd+Shift+R** on macOS) to load the updated JavaScript.

Do not run both versions against the same database. Do not reopen the upgraded database with the old code. If you need to revert, use the separate pre-upgrade backup with the old version.

The upgrade adds tables/columns, preserves account hashes and draft JSON, fills campus/term and snapshots program requirements, and can run repeatedly. Older free-text education/reference/supplemental notes appear under **Previous-version notes (retained)**. Re-enter those into the new structured sections before submission; the original notes remain stored.

## Run on Windows (PowerShell)

Check that your JDK and Maven are installed:

```powershell
java -version
javac -version
mvn -version
```

For the existing copied database, run:

```powershell
mvn clean package -DskipTests
mvn spring-boot:run
```

Open **http://localhost:8080**. Keep the terminal running. Stop with Ctrl+C.

For a brand-new database only, set the initial administrator password before starting:

```powershell
$env:GDAS_ADMIN_PASSWORD = Read-Host 'Choose an initial admin password (12+ characters)'
mvn spring-boot:run
```

The initial username is `admin`. This password variable only bootstraps an empty database; it does not reset existing credentials. Passwords need at least 12 characters and at most 72 UTF-8 bytes.

## Run on macOS / Linux

From the new project root, after copying your stopped database:

```bash
mvn clean package -DskipTests
mvn spring-boot:run
```

For a fresh database in bash:

```bash
read -s -p 'Initial admin password: ' GDAS_ADMIN_PASSWORD
export GDAS_ADMIN_PASSWORD
mvn spring-boot:run
```

For zsh, use `read -s 'GDAS_ADMIN_PASSWORD?Initial admin password: '` and then `export GDAS_ADMIN_PASSWORD`.

The packaged alternative is `java -jar target/ua-gdas-0.2.0.jar`. Always launch from the project root so `./data/admissions` points to the same database.

## New workflows

- **Applications**: choose a program/campus/term, save personal data, add multiple education rows and at least three references, answer supplemental questions, then upload documents.
- **Documents**: upload PDF/DOC/DOCX up to 10 MB. Each education row needs its own transcript. CV is required; a statement can be typed or uploaded. English proficiency proof is required when International applicant is Yes.
- **Fee**: record a simulated payment. No real card details, payment provider or charge is involved.
- **Submit**: use the checklist. Java blocks incomplete applications and records the original submission timestamp on success.
- **Amend**: submitted applications remain editable until a final decision. Updates must remain complete. Required submitted documents can be replaced, but not deleted.
- **Advisors**: admin assigns an approved ADVISOR to programs from Programs → Assign advisors. An advisor can create a new program (automatically assigned to them), manage only assigned programs, and access/edit their applications.
- **Messages**: applicants see status events and staff messages. Admin/assigned advisor can send in-app messages. No email is sent.
- **References**: applicant requests an invitation beside a saved reference. Admin/assigned advisor opens the application and selects **Open one-time simulated email previews**. Copy the login and code into a separate browser/private window at **http://localhost:8080/#reference**. A referee can submit one typed letter OR one PDF/DOC/DOCX attachment. Applicant receives a receipt status but cannot read the letter.

The local email preview is held in memory and shown once to authorized staff. It is lost on restart; reissue the invitation if needed. Codes expire after seven days, are revoked on reissue/reference-email change, and become unusable after submission. Only the code hash is persisted. Never paste the credential into an applicant-visible message.

## Tests

The automated tests use separate in-memory databases and a temporary file for the upgrade test; they do not alter your `data` folder. They need a bootstrap password for their empty test databases. Use your existing terminal variable, or set a test-only value before running:

```powershell
$env:GDAS_ADMIN_PASSWORD = 'Test-only-bootstrap-403!'
mvn clean verify
```

Changing this variable does not change the admin password in your existing database. On bash/zsh, use `export GDAS_ADMIN_PASSWORD='Test-only-bootstrap-403!'` followed by `mvn clean verify`.

Reports: `target/surefire-reports`. See `docs/TEST_RESULTS.md`, `docs/SPRINT_STATUS.md`, and `docs/DEMO_CHECKLIST.md` for test scope, Jira mapping and acceptance steps.

## Source layout

- `src/main/java/edu/arizona/gdas/`: security, accounts, programs, applications, uploads, reference workflow and HTTP controllers.
- `src/main/resources/static/`: browser interface.
- `src/main/resources/schema.sql`: initial schema and repeatable v0.2 upgrade statements.
- `src/main/java/edu/arizona/gdas/DataUpgrade.java`: existing-draft program snapshot backfill.
- `src/test/`: regression, Sprint 2 and file-upgrade tests.
- `.github/workflows/build.yml`: Maven verification on pushes and pull requests.

## Boundaries

This is a local course implementation with emulated university data. The server binds to 127.0.0.1. Real email/payment/UA services are not connected. File checks verify size, extension and basic format (with DOCX expansion limits); there is no antivirus scanning or full document-content validation. H2 file encryption and HTTPS are not configured.

Reviewer assignment, scoring, internal committee discussions, final decisions, admissions correspondence, matriculation, analytics and reporting belong to later sprints. The backend already restricts reviewer reads to assigned applications, but the reviewer-assignment/scoring UI is not part of this update. IT and reference account roles cannot read applicant records. The separate reference portal authenticates an invitation capability rather than granting a normal applicant account.

See the scope decision and implemented permission matrix in `docs/ARCHITECTURE.md`. Team/instructor acceptance remains necessary before moving Jira issues to Done.
