# Keep existing v0.1 data when applying this patch

Fresh databases need no special flags. Flyway runs V1 and V2 automatically. The root schema.sql is retained only as a frozen v0.1 reference; Spring SQL script initialization is disabled so that Flyway is the only schema initializer. This follows the [Spring Boot guidance on database initialization](https://docs.spring.io/spring-boot/3.5/how-to/data-initialization.html).

For an existing database created by the exact supplied v0.1 source:

1. Stop the application and preserve a copy of the whole data/ directory. Do not copy a live H2 database.
2. Review that this is the original five-table v0.1 schema. V1 is byte-identical to the supplied schema.sql. Do not baseline an unknown or independently modified database.
3. Apply the source changes and run `mvn clean verify` (tests use separate in-memory databases).
4. For the first upgraded startup only, set `GDAS_BASELINE_V1=true`. This tells Flyway that the original schema is already present, then runs V2.
5. Confirm startup/migration success and verify existing users, programs and drafts. Stop the app, remove the flag and start normally. Keep the backup until satisfied.

PowerShell, from the project root while Java is stopped:

```powershell
Copy-Item -Path data -Destination data-backup-before-sxft8 -Recurse
$env:GDAS_BASELINE_V1 = 'true'
mvn spring-boot:run
# After stopping with Ctrl+C:
Remove-Item Env:GDAS_BASELINE_V1
```

macOS/Linux, from the project root while Java is stopped:

```bash
cp -a data data-backup-before-sxft8
GDAS_BASELINE_V1=true mvn spring-boot:run
```

Choose a new backup destination if that folder already exists. Retain the same GDAS_DB_PASSWORD used by the old database. The bootstrap administrator password only creates an account on an empty account table; it does not reset an existing password.

V2 preserves existing account/program/application IDs, credentials and draft details; adds an empty other_requirements value to old programs; backfills offering pairs from old campus/term columns; attaches existing applications to their original pair; and adds advisor/fixture tables. Grants are empty until explicitly configured. No existing database is automatically adopted by default. Baseline semantics are documented in the [Flyway baseline-on-migrate reference](https://documentation.red-gate.com/flyway/reference/configuration/flyway-namespace/flyway-baseline-on-migrate-setting).

MigrationTests covers fresh migration, explicit original-schema upgrade, data preservation, idempotence and refusal to adopt an unrelated nonempty schema without an explicit baseline. Real user data was not accessed or migrated during this work. Before sharing/multi-user deployment, separately address existing project security and lifecycle limitations.
