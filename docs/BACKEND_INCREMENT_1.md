> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

> November 29 UI update: the formerly missing input controls are now available. See [MINIMAL_INPUT_UI.md](MINIMAL_INPUT_UI.md). Earlier frontend limitations below describe the November 23 snapshot.

# Backend increment 1 — application data foundation

Date: November 23, 2026 (America/Phoenix).
Source baseline: `JoseACorrales9/SFWE403Group8`, main commit `b6d91924a63012d5341ed8bbc22a8fb57e91bfd4`.
Delivery: complete source ZIP; no remote branch, commit, pull request, Jira update or real email delivery.

This increment implements tuition and structured program requirements (BE-007/008), supporting documents (BE-012), and password-session revocation (BE-033). It advances structured application data and submission validation (BE-010/011), with regression tests and API documentation (BE-037/038). The remaining tracker items are not claimed complete.

## Run and test

Use a JDK 17 or newer and Maven. Open the extracted folder containing `pom.xml`.

Windows PowerShell:

```powershell
$env:GDAS_ADMIN_PASSWORD = Read-Host 'Initial admin password (12+ characters)'
mvn clean verify
mvn spring-boot:run
```

macOS zsh:

```zsh
read -s 'GDAS_ADMIN_PASSWORD?Initial admin password (12+ characters): '
export GDAS_ADMIN_PASSWORD
mvn clean verify
mvn spring-boot:run
```

Open `http://localhost:8080`. Existing file-backed databases remain supported. The environment variable sets the initial administrator password only when no account exists. Stop the application and copy your existing `data` directory before testing against an existing database. The archive contains no real database or account credentials.

**Frontend handoff:** Browser pages are retained from the baseline. They can still save drafts. Successful final submission now requires the expanded fields and supporting documents described here; the baseline forms alone do not collect all of them. Use the API example below to test this increment, and connect the frontend forms to these APIs as the next team handoff. No new document picker, structured reference editor or tailored-question rendering is included.

## Authentication and errors

All routes below require an approved, unlocked account. Existing ownership and assignment checks apply. Changes require the CSRF token from `GET /api/csrf`, sent under its returned `header` name with its returned `token` value. Retain the same session cookies when retrieving the token, logging in and sending requests. Refresh the token after login. Mutation without CSRF returns 403; anonymous reads return 401.

Errors normally contain `message`. Submission completeness failures return HTTP 400 with both `errors` (strings for existing clients) and `field_errors` (`field`/`message` objects). Dot-separated paths identify nested fields, for example `education.0.gpa`, `answers.research`, and `documents.TRANSCRIPT`. Failed submission changes neither saved details, status, timestamps nor message history.

## Program requirements

| Method and route | Authorization | Behavior |
|---|---|---|
| `GET /api/programs/{id}/requirements` | Same catalog visibility as the baseline | Returns tuition, currency, free text, structured questions and required document categories |
| `PUT /api/programs/{id}/requirements` | ADMIN or an advisor assigned to this program | Merges supplied fields; validates and persists the result atomically |

Example update:

```json
{
  "tuition_resident": "523.45",
  "tuition_nonresident": "1200.00",
  "other_requirements": "Include a research interests essay.",
  "required_documents": ["ESSAY"],
  "question_definitions": [
    {"id":"research", "label":"Research interests", "type":"TEXT", "required":true, "max_length":500},
    {"id":"hours", "label":"Weekly availability", "type":"NUMBER", "required":false, "min":0, "max":40},
    {"id":"track", "label":"Preferred track", "type":"CHOICE", "required":true, "options":["Thesis","Project"]},
    {"id":"funding", "label":"Funding explanation", "type":"TEXT", "required":true, "when":{"field":"requires_funding","equals":true}}
  ]
}
```

Tuition is USD **per unit**, distinct from the existing application `fee`. Resident and nonresident rates accept amounts from 0 through 99,999,999.99 with at most two decimal places. Foreign applicants use the nonresident rate unless resident eligibility applies. Null means unspecified, rather than zero. Omitting a field preserves it; null explicitly clears a tuition rate. Existing program creation/update requests retain their original string fields and cannot erase this separate contract. Program catalog rows and application detail reads also expose the tuition columns and `other_requirements`; use this requirements route for parsed arrays.

Question IDs are unique within a program, match `[a-z][a-z0-9_]{0,49}`, and should remain stable once answers exist. At most 30 questions are accepted. Supported types are TEXT, NUMBER, BOOLEAN and CHOICE. `label`, `type`, `id` and boolean `required` are mandatory. TEXT supports `max_length` 1–4000; NUMBER supports numeric `min`/`max`; CHOICE requires 1–30 distinct options. Conditions support the boolean application fields `international`, `has_sponsor`, `has_ta_ra` and `requires_funding`, compared with boolean `equals`. Definitions with unknown fields, invalid bounds or invalid conditions are rejected. Inactive questions are not required; their saved answers are retained. Unknown answer IDs are rejected at submission. Legacy free-text `questions` remains stored separately and is not automatically interpreted as executable rules. Current definitions apply when submitting; requirement versioning remains future work.

## Draft and submission data

Existing routes now accept JSON objects containing nested records as well as legacy string fields:

| Method and route | Behavior |
|---|---|
| `POST /api/applications/{id}` | Owner or ADMIN saves incomplete data until a final decision. Top-level supplied fields merge into saved details. An array or nested object supplied at a key replaces that whole value. |
| `POST /api/applications/{id}/submit` | Owner applicant merges current fields with the saved draft, validates and submits atomically before the program deadline. An absent body validates the saved draft. |
| `GET /api/applications/{id}` | Existing authorized application read; `details` remains a JSON-encoded string for backward compatibility. |

Example complete domestic application (when the program has no extra required questions):

```json
{
  "full_name":"Alice Applicant",
  "pronoun":"she/her",
  "mailing_address":"123 Main Street, Tucson AZ 85719",
  "email":"alice@example.test",
  "phone":"555-0100",
  "date_of_birth":"2000-01-01",
  "citizenship":"US",
  "country_of_birth":"US",
  "residence":"US",
  "ethnicity":"Other",
  "military":false,
  "tuition":true,
  "international":false,
  "has_sponsor":false,
  "has_ta_ra":false,
  "requires_funding":false,
  "statement":"My graduate study goals are ...",
  "education":[
    {
      "degree":"BS Software Engineering",
      "university":"University of Arizona",
      "degree_type":"Bachelors",
      "credits":120,
      "degree_start":"2022-08-01",
      "degree_received":"2026-05-15",
      "gpa":3.8,
      "gpa_scale":4
    }
  ],
  "reference_contacts":[
    {"name":"Dr One","title":"Professor","affiliation":"University A","email":"one@example.test"},
    {"name":"Dr Two","title":"Professor","affiliation":"University B","email":"two@example.test"},
    {"name":"Dr Three","title":"Supervisor","affiliation":"Company C","email":"three@example.test"}
  ],
  "answers":{}
}
```

Upload TRANSCRIPT and RESUME documents to this application before submitting. A personal statement is required as text; an ESSAY attachment is additionally required only if the program requests it. Degree program, campus and term come from the application's selected program and are not trusted from applicant fields. Submitted timestamps are generated by the server.

Required personal text fields are the ones shown above except `pronoun`. Ethnicity uses the requirement's categories: Caucasian, Hispanic, Black, European, Asian, Indian, American Indian, Arabic/Middle Eastern, Other. Date of birth must be a valid date that is not in the future. `military`, `tuition` (resident eligibility), `international`, `has_sponsor`, `has_ta_ra` and `requires_funding` require boolean answers. Native JSON booleans are preferred; true/false, yes/no or y/n strings are accepted for legacy boolean fields. Optional `gender`, `visa`, `prior_ua`, NetID and other legacy fields continue to round-trip in details. Additional visa or UA affiliation details remain optional, as the requirements specify when applicable.

`education` supports 1–20 records. Every record needs degree, university, degree_type, credits, degree_start, degree_received and gpa. Credits must be nonnegative. GPA is between zero and its scale; the default scale is 4, and an explicit `gpa_scale` greater than zero and at most 100 supports other grading systems. Graduation may be anticipated in the future but cannot precede the start date. Legacy single-record degree/university/degree_type/credits/degree_start/degree_received/gpa fields are validated if `education` is absent. Legacy free-text `education_history` remains intact. Structured `reference_contacts` requires 3–20 contacts, each with name, title, affiliation and a distinct valid email; optional contact fields such as phone round-trip. Old free-text `references` remains readable but does not replace structured contacts for new submissions. Three **completed recommendation letters are not required** for submission.

Conditional rules:

| Flag | Additional required data |
|---|---|
| `has_sponsor=true` | `sponsor_name`, `sponsor_contact` |
| `has_ta_ra=true` | `ta_ra_details` (program/location/experience) |
| `requires_funding=true` | boolean `tuition_scholarship_sufficient` |
| `international=true` | `english_test_date` as YYYY-MM, nonnegative `english_score`, ENGLISH_TEST supporting document |

International status is an explicit application field; it is not guessed from free-text citizenship. GPA-scale and these boolean field names are API conventions for the frontend handoff. Payment simulation, its data schema and whether a payment is a prerequisite still require SCOPE-04; this increment does not charge or store payment-card data.

Drafts may be incomplete or contain unfinished dates/numbers. Every save/submission enforces a 20,000-character serialized details limit, 80 top-level keys, 4,000 characters per string and bounded nesting/record counts. Completeness is checked at submission. Existing pre-decision submitted-application editing remains permitted; completeness is not re-enforced on each draft edit. Replacement of a nested value replaces the whole value; to remove an optional value explicitly send null or an empty value.

## Supporting documents

| Method and route | Behavior |
|---|---|
| `POST /api/applications/{id}/documents` | Multipart fields: `document_type`, `file`, optional `replace_id`. Creates a metadata row and stores bytes in H2; replacement is atomic. |
| `GET /api/applications/{id}/documents` | Returns metadata only: id, application_id, document_type, file_name, content_type, file_size, uploaded_by, created_at. |
| `GET /api/applications/{id}/documents/{documentId}` | Downloads bytes as an attachment with `no-store` and `nosniff` headers. |
| `DELETE /api/applications/{id}/documents/{documentId}` | Deletes the specified application's file before a final decision. |

Types: TRANSCRIPT, RESUME, ESSAY and ENGLISH_TEST. Multiple files per category are supported. Owner applicants and ADMIN can upload/replace/delete until a final decision; owners, ADMIN, assigned advisors and assigned reviewers can list/download. IT, REFERENCE and other applicants cannot access these files. Advisor/reviewer permissions are checked from current database assignments. Recommendation letters use their existing confidential invitation routes, not this table; applicants do not gain access to them.

Accepted formats: PDF, DOC and DOCX, nonempty and at most 10 MiB per file. Filenames are reduced to a safe basename. Declared content type, extension and file signatures are checked; DOCX additionally requires Word document package entries and bounded decompression. These checks do not constitute malware scanning or full document parsing. List responses never contain document bytes. Multipart transport limits return HTTP 413; validation within the service returns HTTP 400. File IDs are checked against the application on all routes. Replacing an unknown/foreign ID or uploading an invalid replacement leaves existing bytes intact. Deleted files are removed rather than versioned; replacement receives a new ID. List metadata after replacement to update client references. Per-education-entry transcript linkage remains a follow-up to BE-010; completeness currently verifies the application's document categories.

## Password changes and sessions

`POST /api/me/password` accepts `{"current_password":"...","password":"..."}`. It requires the existing password, CSRF and the same 12-character/72-UTF-8-byte limit used by registration. Invitation accounts use invitation resend instead. A successful self-change, two-answer recovery, or administrator password update invalidates all that account's existing real login sessions on their next request, including the changing session. A new login with the new password succeeds. Other accounts' sessions are unaffected. Passwords and hashes are not exposed by account APIs. Sessions created by older application versions should be cleared by a normal server restart when deploying this ZIP.

## Database compatibility and remaining work

Startup SQL adds nullable tuition columns, requirement-definition columns with safe empty defaults, and a new BLOB-backed `application_documents` table/index. It does not drop or rewrite existing application JSON or change stored recommendation letters. `BackendPersistenceTests` starts from the baseline schema fixture, applies startup migration, writes tuition/files, reopens the database, reruns migration and checks that existing drafts and new data remain intact.

This is the first backend increment. BE-003/005 permissions/account management, payment, lifecycle mapping, internal messages, email/reminders, official admission processing, expanded reporting/analytics and deployment evidence remain tracked. BE-010/011 stay partial because per-education transcript linkage, payment policy/data and final team field-contract acceptance remain outstanding. The UI, scholarship scope and scoring decisions are outside this implementation. See `BACKEND_TRACKER.md` for all remaining IDs and `BACKEND_TEST_RESULTS.md` for the final verification result.

