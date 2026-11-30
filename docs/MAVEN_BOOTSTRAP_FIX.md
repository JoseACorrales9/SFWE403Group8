> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# Maven test bootstrap fix

The uploaded output showed 70 tests, zero assertion failures and 67 errors. Most entries were Spring's context-failure-threshold messages, meaning an earlier application startup failure prevented dependent tests from running. That excerpt did not contain the original nested cause, so it cannot by itself prove which startup exception happened on the user's computer.

Source inspection identified an environment-dependent test setup: SeedData read GDAS_ADMIN_PASSWORD directly using System.getenv. Each Spring test creates an empty in-memory database, so every test context required that external environment variable to bootstrap admin. Earlier local Java verification explicitly supplied it, and the GitHub workflow supplies it. A terminal without that variable can therefore fail all 67 Spring-context tests while standalone tests pass.

## Change

SeedData now obtains GDAS_ADMIN_PASSWORD through Spring's Environment. Normal environment-variable configuration still works. Each of the five Spring test classes sets an explicit test-only bootstrap password in its own test properties, which override unrelated terminal values. Test credentials are not defaults in production configuration. A dedicated unit test proves an empty normal configuration still refuses to bootstrap a fresh database without an explicit password.

## Use

Extract the complete fixed project into a fresh folder. In the folder containing pom.xml:

```powershell
mvn clean verify
```

No administrator-password environment variable is needed to run the tests. To start a fresh normal application database afterward:

```powershell
$env:GDAS_ADMIN_PASSWORD = Read-Host 'Choose the initial admin password (12+ characters)'
mvn spring-boot:run
```

Existing databases keep their current administrator credentials. No database deletion or password reset is needed for this test fix.

If the build still fails, collect the first complete failure (not just the final summary):

```powershell
mvn clean verify *> verify-full.log
```

Send verify-full.log or the failing target/surefire-reports/*.txt report containing its nested Caused by lines. Avoid retrying with a higher Spring context-failure threshold: that repeats the same failing startup rather than fixing it.

## Verified result

Full clean Maven verification completed with GDAS_ADMIN_PASSWORD explicitly removed from the process environment: **71 tests, zero failures, zero errors, zero skipped; BUILD SUCCESS**, including Spring Boot JAR packaging. OpenJDK 21.0.13.1, Maven 3.9.11, Java 17 compilation target. All 14 existing JavaScript tests and the DOM input-form test also passed.

