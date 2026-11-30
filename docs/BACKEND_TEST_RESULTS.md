> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

> Current build-fix verification: **71 Java tests passed with GDAS_ADMIN_PASSWORD unset**, and Maven clean verify reported BUILD SUCCESS. All 14 JS tests and the DOM input check also passed. Details: [MAVEN_BOOTSTRAP_FIX.md](MAVEN_BOOTSTRAP_FIX.md). The remainder is historical increment evidence.

> Test bootstrap fix: see [MAVEN_BOOTSTRAP_FIX.md](MAVEN_BOOTSTRAP_FIX.md). Tests now set their own temporary database bootstrap password.

> November 29 UI update: the formerly missing input controls are now available. See [MINIMAL_INPUT_UI.md](MINIMAL_INPUT_UI.md). Earlier frontend limitations below describe the November 23 snapshot.

# Backend increment 1 verification

Date: November 23, 2026 (America/Phoenix).
Baseline: main `b6d91924a63012d5341ed8bbc22a8fb57e91bfd4` of JoseACorrales9/SFWE403Group8.
Scope: local source ZIP, with no remote commit, PR or CI claim.

## Final build

`mvn -B clean verify` completed successfully: **70 tests, 0 failures, 0 errors, 0 skipped**. The standard project POM and CI workflow were retained. Runtime: OpenJDK 21.0.13, Maven 3.9.11; compiler target Java 17. The execution environment needed a temporary Maven proxy configuration and local dependency cache; neither is included or needed in the delivered project.

| Test class | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| AdmissionsTests | 20 | 0 | 0 | 0 |
| ApplicantDashboardTests | 7 | 0 | 0 | 0 |
| BackendFoundationTests | 19 | 0 | 0 | 0 |
| BackendPersistenceTests | 1 | 0 | 0 | 0 |
| InvitationMailerTests | 2 | 0 | 0 | 0 |
| RecommendationInvitationTests | 10 | 0 | 0 | 0 |
| RoleAccessTests | 11 | 0 | 0 | 0 |
| **Total** | **70** | **0** | **0** | **0** |

The original 50 Java tests remain, including updated submission fixtures reflecting the stronger required-data contract. This increment adds 19 backend foundation cases and one migration/reopen case. Tests cover tuition validation/scoping, typed/conditional questions, document bytes and safe metadata, ownership/assignment revocation, atomic replacement and rejection, CSRF, file format/size checks, repeating records and legacy fields, domestic/international validation, conditional sponsor/TA/RA/funding rules, payload limits, submission atomicity and password changes/recovery across actual authenticated sessions.

`BackendPersistenceTests` uses the original baseline schema fixture, inserts an existing draft, applies startup migration, writes tuition and supporting-file bytes, reopens the file-backed database through a new datasource, reruns migration, then confirms legacy data, definitions, rates and bytes survive. This verifies backend persistence and additive schema compatibility; it is not an operating-system backup/restore demonstration.

## Existing frontend regression

`node --test src/test/js/*.test.cjs` passed **14 tests**, with no failures or skipped tests. Existing static browser assets were preserved. These tests do not establish frontend support for the new APIs or replace browser acceptance testing.

## Packaged application smoke check

The packaged Spring Boot JAR was started with a fresh in-memory database on a temporary loopback port. Actual HTTP checks exercised CSRF retrieval, administrator login, tuition update, synthetic account registration and approval, applicant login, two real multipart supporting-document uploads, complete application submission and metadata-only document listing. No external email or University service was contacted.

## Limits

The Java 17 bytecode target was compiled and tested on JDK 21; a separate JDK 17 runtime was not exercised locally. Full browser/mobile acceptance, configured SMTP, infrastructure HTTPS/privacy review, load/backup testing and the remaining backend tracker items are not claimed complete. No remote GitHub Actions run was triggered. Payment and lifecycle scope decisions remain open.

