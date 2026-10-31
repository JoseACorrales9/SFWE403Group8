# SXFT8-36: representative emulated university data

The fixture is `src/main/resources/emulation/university-data.json`. Every person, university history, contact and record in it is synthetic. The three original starter program names are illustrative, not official university listings. No external university systems are contacted.

## Dataset and loading

The normal profile keeps the bootstrap administrator and three original program examples. The `demo` profile selects a separate `data/demo-admissions` H2 database and imports fixture version `sxft8-demo-v1` once. There are 16 accounts including the bootstrap administrator, five programs including the three originals, seven application snapshots, three reviewer assignments and one emulated active-student record.

Set `GDAS_ADMIN_PASSWORD` and `GDAS_DEMO_PASSWORD` to chosen local passwords of at least 12 characters and at most 72 UTF-8 bytes. Demo accounts use the chosen demo password; the bootstrap administrator uses the admin password. No password is stored in the JSON. Demo recovery answers are randomly generated; an administrator can reset passwords. Existing passwords are never reset by rerunning the importer.

macOS zsh:

```zsh
read -s 'GDAS_ADMIN_PASSWORD?Initial administrator password: '
export GDAS_ADMIN_PASSWORD
read -s 'GDAS_DEMO_PASSWORD?Demo account password: '
export GDAS_DEMO_PASSWORD
mvn clean verify
mvn spring-boot:run -Dspring-boot.run.profiles=demo
```

Windows PowerShell:

```powershell
$env:GDAS_ADMIN_PASSWORD = Read-Host 'Initial administrator password'
$env:GDAS_DEMO_PASSWORD = Read-Host 'Demo account password'
mvn clean verify
mvn spring-boot:run '-Dspring-boot.run.profiles=demo'
```

Open http://localhost:8080. Stop with Ctrl+C. The demo profile does not migrate or delete the ordinary `data/admissions` database. Do not point a demo import at a database containing real applicants.

## Personas and expected behavior

| Username | Role/state | Scenario |
|---|---|---|
| admin | Approved ADMIN | Manage users, grants and all degree programs |
| demo_draft | APPLICANT, IN_PROCESS / UNDECIDED | Deliberately incomplete draft |
| demo_submitted | APPLICANT, SUBMITTED / UNDECIDED | Submitted snapshot; military affiliation example |
| demo_review | APPLICANT, IN_REVIEW / UNDECIDED | International applicant, English test fields, Distance / Spring 2028 |
| demo_recommend | APPLICANT, IN_REVIEW / RECOMMEND | Positive review snapshot |
| demo_deny | APPLICANT, IN_REVIEW / DENY | Negative decision snapshot |
| demo_defer | APPLICANT, IN_REVIEW / DEFER | Deferred snapshot |
| demo_matriculate | APPLICANT, IN_REVIEW / INTENT_TO_MATRICULATE | Emulated accepted-student source record |
| demo_pending | Unapproved APPLICANT | Sign-in denied |
| demo_locked | APPLICANT with five login failures | Sign-in denied until admin unlock |
| demo_advisor | ADVISOR | Create within Engineering; edit assigned Software Engineering program |
| demo_unassigned | ADVISOR without grants | Cannot create/edit programs |
| demo_reviewer_a / demo_reviewer_b | REVIEWER | Reviewer data source; no working reviewer portal implied |
| demo_reference | REFERENCE | Role-denial test for program creation |
| demo_it | IT | Role-denial test for program creation |

`Demo Interdisciplinary Systems` offers Main/Fall 2027, Online/Fall 2027 and Distance/Spring 2028, has a $90.50 fee and other-specific-requirements text. `Demo Closed Research Program` has a past deadline and a zero fee. The application snapshots cover three statuses, five decision values, all three campuses, two terms, domestic/international data, demographic reporting examples, varied GPA values and Bachelor/Masters education histories. Applications reference four distinct programs across both degree levels and colleges. The original programs cover Masters and Doctorate levels and Engineering and Science colleges.

## Data dictionary and integrity

- `accounts`: unique fictional username, role, approval/lock flags and test-only contact data; advisor college and program grants are explicit.
- `programs`: the same request fields as the create-program API, with an array of campus/term pairs.
- `applications`: stable fixture key, account/program references, selected offering, status, separate decision, submitted timestamp (null for a draft), and draft-form details. Payment and document fields are explicit placeholders.
- `reviewer_assignments`: account/application references and synthetic recommendation values. Imported into `emulated_reviewer_assignments`; this table grants no API permissions.
- `active_students`: synthetic student key, accepted application reference and term. Imported into `emulated_active_students`; it does not create a university account.
- `emulated_seed_history`: records successful import version. A rerun preserves edits and creates no duplicates. Account/program name collisions fail before import; the transaction rolls back partial fixture writes.

`EmulatedDataTests` verifies counts, role/state/campus diversity, hashed passwords, denied sign-ins, references, timestamps and repeat-import behavior. `AdmissionsTests.demoImporterIsOffByDefault` checks opt-in behavior. Dataset validation is not evidence that lifecycle transitions, reviewer access, transcripts, payments, acceptance letters or real university integrations work. Fixed dates are deliberate fixtures; refresh the fixture version and deadlines before a later demonstration when 2027 deadlines expire.
