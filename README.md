> Test bootstrap fix: see [MAVEN_BOOTSTRAP_FIX.md](docs/MAVEN_BOOTSTRAP_FIX.md). Tests now set their own temporary database bootstrap password.

# UA-GDAS — Java starter, version 0.1

A local SFWE 403 graduate admissions application. This is the first implementation increment for the actual Sprint 1 and Sprint 2 issue lists, not a claim that all those issues are Done. See docs/SPRINT_STATUS.md.

## Backend increment 1 (November 23, 2026)

This ZIP adds program tuition, typed/conditional application questions, structured education/reference data, supporting-document APIs, stronger submission validation, and session revocation after password changes. See [the API and testing guide](docs/BACKEND_INCREMENT_1.md), [current backend tracker](docs/BACKEND_TRACKER.md), and [verification results](docs/BACKEND_TEST_RESULTS.md).

The November 29 input update adds plain application forms for repeating education/reference records, supplemental data, tailored questions and supporting files. Admins and assigned advisors can edit tuition and tailored requirements from Programs. Signed-in accounts can change their password with the current password. See docs/MINIMAL_INPUT_UI.md. Remaining backend tracker work is still outstanding.

## What you need

- A Java JDK 17 or newer (17 or 21 recommended for the project).
- Apache Maven 3.6.3 or newer on PATH.
- Your code editor and a browser. No Node.js or separate database server required.
- Internet access for Maven's first dependency download.

Official installers: https://adoptium.net/temurin/releases/ and https://maven.apache.org/install.html

Open the extracted `ua-gdas` folder, the one containing `pom.xml`, in your editor. If it offers to import a Maven project, accept. Do not open index.html as a file or use Live Server: Spring Boot serves the browser files and API together.

## Windows PowerShell

Verify installation in a NEW terminal after installing Java/Maven:

```powershell
java -version
javac -version
mvn -version
```

From the extracted project directory:

```powershell
$env:GDAS_ADMIN_PASSWORD = Read-Host 'Choose the initial admin password (12+ characters)'
mvn clean verify
mvn spring-boot:run
```

The environment variable stays in this terminal session only. Keep the same terminal for these commands. If `mvn` is not recognized, add the Maven `bin` directory to your PATH and reopen the terminal. `JAVA_HOME` should point at the JDK directory, not its bin directory. The password must contain at least 12 characters and at most 72 UTF-8 bytes.

## macOS / Linux

```bash
java -version
javac -version
mvn -version
read -s -p 'Initial admin password (12+ characters): ' GDAS_ADMIN_PASSWORD
export GDAS_ADMIN_PASSWORD
mvn clean verify
mvn spring-boot:run
```

The `read -s -p` example is for bash. In zsh use `read -s 'GDAS_ADMIN_PASSWORD?Initial admin password: '` followed by `export GDAS_ADMIN_PASSWORD`.

## Open the application

Visit http://localhost:8080 after the log reports the application started.

- Initial username: `admin`
- Initial password: the value you entered above
- The bootstrap password is used only when the database has no accounts. Changing the environment variable later does not reset an existing admin password.
- Keep the terminal running. Stop with Ctrl+C.
- You may also build with `mvn clean package` and run `java -jar target/ua-gdas-0.1.0.jar`.

## First demonstration

1. Sign in as admin. Explore the three emulated graduate programs.
2. Sign out and create a student account. Enter two distinct security questions and remember the answers.
3. Try to sign in before approval: access is denied.
4. Sign in as admin, open Users, and select Approve on the pending account. Use Reject to deny a request; rejected accounts remain unable to sign in. Decision history shows the administrator and timestamp for each decision.
5. Sign in as the student. Choose **Apply to this program** from Programs. The application form opens immediately; Save draft accepts incomplete information, and an existing draft for the same program opens for continuation instead of creating a duplicate.
6. Restart the application and sign in again: the draft remains.
7. As admin or an assigned advisor, open Applications > Recommendation invitations. Enter a fictional recommender name (optional), email, request details and deadline. The default preview mode shows the email once without sending it. Sign out, open its submission link, and sign in with the generated login name and authorization code to submit the letter. Configure SMTP to send real invitations; see below.
8. Test lockout using five incorrect login attempts. Admin can reset the lockout under Manage user.

## Source layout

- `src/main/java/edu/arizona/gdas/`: Java application, security, business logic and API.
- `src/main/resources/static/`: browser HTML, CSS and JavaScript.
- `src/main/resources/schema.sql`: relational table definitions.
- `src/main/resources/application.properties`: local database/server configuration.
- `src/test/java/edu/arizona/gdas/`: automated security and workflow tests.
- `.github/workflows/build.yml`: Maven verification on GitHub pushes and PRs.
- `docs/`: architecture, issue mapping, decisions and outstanding work.

The browser sends requests to Java endpoints under `/api`. Java checks account permissions and reads/writes H2 via JDBC. Spring Security provides sessions and CSRF checks. Passwords and security answers are BCrypt hashes. Invitation tokens are random and only their SHA-256 hashes are stored.

## Data and configuration

The H2 database is created under `data/` relative to the directory where you start Java. Always start in the project root. Stop Java before copying `data/` for a local backup. Do not commit data, passwords or real applicant information. The server binds to 127.0.0.1 and is intended for local course demonstrations. It is not a production deployment or a FERPA certification.

Optional `GDAS_DB_PASSWORD` sets the database credential. Keep the same value on later runs. H2 file encryption and HTTPS are not configured. Do not expose this server publicly.

The bootstrap administrator uses random recovery answers, so it cannot use the public question-based recovery flow. A second administrator can reset its password. For a throwaway local demo, deliberately removing the stopped application's `data/` directory resets ALL data; do not do so if you need the records.

## Testing

Set `GDAS_ADMIN_PASSWORD` before running tests (the tests use a separate in-memory database). `mvn clean verify` runs the tests and packages the application. Reports are in `target/surefire-reports`. GitHub Actions sets a fictional test-only bootstrap password; it is not a deployed account password.

See docs/SPRINT_STATUS.md for remaining acceptance work. In particular, successful draft saving does not mean a complete application can be submitted.

## Account approval (GDAS-009 / SXFT8-38)

Pending requests appear first under Users with Approve and Reject actions. Only an active ADMIN can make decisions or read decision history. Approval enables login; rejection blocks login and protected API access, including access through an existing session. Password recovery cannot enable a pending or rejected account.

Manage user still supports changing Account approved. Changing it to true records approval; changing an enabled account to false records rejection. Saving an unchanged approval flag does not make a new decision. An administrator can reconsider a rejected account by setting Account approved to true. Administrators cannot reject or disable themselves.

Decisions are stored in `account_reviews` with the affected account, administrator, decision and timestamp. Each decision and access change commit in one transaction; repeating the same decision does not duplicate history. The new table is created automatically on startup, including for existing databases. Existing account access flags are preserved; historical decisions made before this change are not backfilled.

## Role-based access (GDAS-013 / SXFT8-39)

ADMIN represents the Graduate College administrator. New accounts use STUDENT; existing APPLICANT accounts remain equivalent. Administrators set roles under Users and grant advisor/program or reviewer/application access under Assignments. Assignment removal takes effect on subsequent requests, including existing sessions.

Advisors manage assigned programs and communicate application status. Reviewers read assigned applications and submit their own comments, recommendations and review progress. ADMIN controls lifecycle statuses, final admission decisions and aggregate Reports. Students manage their own contact information and applications. IT sees Account support for lockout resets only; references see Submit letter. All permissions are enforced by the backend.

See [docs/RBAC.md](docs/RBAC.md) for the permission matrix, API routes, demonstration details and assumptions requiring stakeholder confirmation. In particular, advisor access scope, IT support scope, confidential review visibility and final-decision/deferral rules are proposed rules.

## Application dashboard (GDAS-026 / SXFT8-40)

Students land on Dashboard after login. It shows their applications, current states and decisions, program deadlines, outstanding requests for information and the latest message. Open Status and messages for the timestamped message/request history; use Refresh to retrieve updates. Internal reviews and recommendation letters are not included.

Admins and assigned advisors can open an application's Status and messages screen to create information requests with optional response deadlines and mark requests resolved. See [docs/APPLICANT_DASHBOARD.md](docs/APPLICANT_DASHBOARD.md) for the terminology, API, assumptions and test coverage. UI behavior tests run with `node --test src/test/js/dashboard.test.cjs` (Node.js is optional for running the application).

## Recommendation invitations (GDAS-027 / SXFT8-41)

ADMIN and assigned ADVISOR accounts issue and resend recommendation invitations. Each invitation creates a unique REFERENCE login restricted to one application, with a random authorization code that expires within seven days or at the recommendation deadline, whichever comes first. Resending replaces the code and revokes older sessions. Submission consumes the invitation.

Email includes the submission link, login name, authorization code, applicant/program, request details and deadline. Delivery history distinguishes a preview, pending outcome, SMTP acceptance and failure. The default `GDAS_MAIL_MODE=preview` sends no email; set `GDAS_MAIL_MODE=smtp` and the SMTP/public URL configuration in [docs/RECOMMENDATION_INVITATIONS.md](docs/RECOMMENDATION_INVITATIONS.md) for delivery. Mail-server acceptance does not confirm inbox delivery.

Run all UI behavior checks with `node --test src/test/js/dashboard.test.cjs src/test/js/invitations.test.cjs`. Java integration tests run with `mvn verify`.


## Application filtering and reports

Authorized users can use **Filter applications** to filter the records they are permitted to view by degree program, applicant name, gender, legal residence, campus, term, status and decision. Student results remain limited to the signed-in student's own applications; advisor and reviewer results remain limited to their assignments.

Administrators can generate online application reports. Reports support Current Applicants and Status modes and can be downloaded as CSV from the report screen. CSV output uses quoted fields and guards against spreadsheet formula injection.

## Recommendation letter files

A recommender using a current system-issued invitation can either type a letter or upload a PDF, DOC or DOCX file up to 10 MB. Authorized administrators, assigned advisors and assigned reviewers can download submitted files from the application's Recommendation letters view. The invitation is consumed after successful typed or file submission.

The new file upload, application filtering and detailed CSV report additions have not yet been verified by the current automated test suite or full browser acceptance testing. See `docs/MVP1_MVP2_IMPLEMENTATION_AUDIT.md` and re-run the test steps before marking the corresponding Jira stories Done.
