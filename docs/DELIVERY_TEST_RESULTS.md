# Delivery verification — November 29, 2026 (America/Phoenix)

Base GitHub commit: `553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6`. Checks used fictional accounts and fresh test databases. No real recipients were emailed and no university services were contacted.

| Check | Result | Scope |
|---|---|---|
| Maven clean verify | PASS — 87 tests, zero failures/errors/skips | JDK 21 compiler, Java 17 release target; complete source compiled, tested and packaged. Test suites cover existing admissions, scoped roles, invitations, applicant dashboards, validation/documents, new lifecycle, concurrency, migrations and scale. |
| JavaScript tests | PASS — 14 tests | Existing dashboard and invitation interactions. |
| Input-form DOM check | PASS | Structured education/references, typed/conditional answers, multipart wiring, program configuration and password form. Includes regression preventing reference email/phone from overwriting applicant contact details. |
| Live HTTP + jsdom workflow | PASS | Real packaged backend and current frontend scripts: authenticated portal initialization, draft save, uploads through HTTP, simulated payment, transcript association, explicit acceptance, formal letter/print control, complete reports and advanced filter controls, CSV link, chart controls, support and preview delivery histories. This is DOM execution, not visual rendering. |
| Production-profile smoke check | PASS | HTTPS startup with ephemeral self-signed test certificate, an AES-encrypted file database, HSTS and Secure/HttpOnly/SameSite=Strict session cookie; CSRF endpoint works over TLS. The test bypassed certificate trust for its disposable local certificate. No production certificate deployment was tested. |
| Local concurrent service check | PASS | 2,000 application records, six workers, 24 filtered/paginated queries, no failures; scope and counts preserved. See measurement below. In-memory H2 on this host; service calls, not a sustained HTTP/network or multi-instance benchmark. |
| Migration / restart | PASS | Legacy file database migrated additively, startup SQL rerun, reopened data preserved: drafts, tuition/questions, document bytes, campus/term, payment, transcript links, letters, admitted records and Registrar events. |
| Concurrent acceptance | PASS | Two requests converge on one admitted-student record and one simulated Registrar event; explicit agreement and tuition validation tested. |
| JAR/resource consistency | PASS | Included schema, properties and frontend assets match packaged JAR resources byte for byte. |
| Real visual browser/device test | NOT VERIFIED | The installed Chromium launcher points to a missing executable. No rendered mobile/desktop screenshots or cross-browser compatibility claim is made. An optional Playwright workflow is supplied for a machine with Chromium. |
| SMTP/institutional acceptance | NOT VERIFIED | SMTP adapter is unit-tested; local workflows use preview mode. Inbox delivery, physical mailing, institutional policies, real deployment and FERPA acceptance remain operational work. |

Local measurement (not an SLA):

```text
SCALE_CHECK applications=2000 concurrent_workers=6 requests=24 failures=0 elapsed_ms=560.5 median_ms=125.5 p95_ms=290.4
```

The build used already available Maven dependencies offline. UI checks used the available cached jsdom 31.0.1 installation. An offline npm install lacked one archive, so a clean npm ci installation was not verified here; the project includes package.json and a consistent lockfile for a normal online install with Node 24+.

The original source review is retained in source-review.md. IMPLEMENTATION_STATUS.md identifies the exact implemented scope and the unresolved section 8 scholarship-specific interpretation. Test results must not be used to claim those scope conflicts or external acceptance activities are complete.
