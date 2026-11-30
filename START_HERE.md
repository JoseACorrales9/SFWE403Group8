> Build fix: tests now supply a test-only bootstrap password; `mvn clean verify` no longer requires GDAS_ADMIN_PASSWORD in your terminal. Normal first-run application startup still requires your chosen administrator password. See docs/MAVEN_BOOTSTRAP_FIX.md.

# Complete project replacement — conflicts resolved

This is the complete UA-GDAS source project, with the 11 resolved files already applied. It includes the backend increment, minimal input forms, tests, documentation, examples, pom.xml and GitHub workflow. It is not an overlay. No .git folder, real database, credentials or build output is included.

## Run in a new folder

Extract this ZIP and open the UA-GDAS folder containing pom.xml. Use JDK 17 or newer and Maven. In Windows PowerShell:

```powershell
mvn clean verify
$env:GDAS_ADMIN_PASSWORD = Read-Host 'Initial admin password (12+ characters)'
mvn spring-boot:run
```

Open http://localhost:8080. Initial username: admin. Its initial password is the value entered above. Existing databases retain their existing passwords.

To preserve existing accounts/applications, stop the old application first, back up its data folder, and copy that data folder into this project's root before starting it. Retain any existing environment settings separately.

## If completing the merge in your existing Git repository

Keep the existing .git directory. Copy this project's files into that repository. File replacement does not clear Git's unresolved index entries; stage the resolved paths explicitly:

```powershell
git add -- README.md docs/ARCHITECTURE.md docs/SPRINT_STATUS.md docs/TEST_RESULTS.md
git add -- src/main/java/edu/arizona/gdas/ApiController.java src/main/java/edu/arizona/gdas/ApplicationSubmissionController.java src/main/java/edu/arizona/gdas/SecurityConfig.java
git add -- src/main/resources/schema.sql src/main/resources/static/app.js src/test/java/edu/arizona/gdas/AdmissionsTests.java src/test/js/dashboard.test.cjs
git diff --name-only --diff-filter=U
```

The last command must print nothing. Then run mvn clean verify. Only after BUILD SUCCESS, review git status and commit the merge:

```powershell
git status
git commit -m "Resolve merge conflicts and retain backend and input forms"
```

No pull, reset, force push or remote change was performed to produce this package. This is the complete project assembled from the earlier full package and the reviewed conflict resolution; nonconflicted local edits not supplied to this chat cannot be included. Remaining tracker requirements are still outstanding.

## Verification

The full archive was scanned for Git conflict markers and checked for required project files and all 11 resolved paths. JavaScript syntax, 14 existing JS tests and the DOM input-form test were rerun. Java/schema source is unchanged from the previous full package; its historical backend result was 70 passing Java tests. Run Maven locally to verify your installation and any additional local files.
