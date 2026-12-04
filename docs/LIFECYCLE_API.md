# Admissions lifecycle API

All routes below require an active approved account. All writes also require the existing `/api/csrf` header/token and session. Application ownership/assignments are checked in the database on each request. Administrator means College ADMIN. Assigned advisor means an ADVISOR assigned to the application's program.

| Method and path | Permission | Contract |
|---|---|---|
| GET `/api/programs` | Authenticated roles, excluding invitation-only letter logins | Complete catalog metadata with `can_edit`; metadata visibility does not grant application access. |
| POST `/api/programs` | ADMIN or ADVISOR | Existing program contract; advisor-created programs automatically assign their creator. Updating an existing program remains assignment-scoped. |
| GET `/api/users` | ADMIN / IT | Public account details; password and recovery-answer hashes excluded. |
| POST `/api/users/{id}` | ADMIN / authorized IT | Full account contract with editable `net_id`. Only ADMIN changes role or privileged accounts. |
| POST `/api/users/{id}/retire` | ADMIN / authorized IT | Deactivate and audit rejection; preserves academic records. Self-retirement is blocked. |
| GET `/api/applications/{id}/lifecycle` | Application owner / authorized staff | Payment, intent, formal-letter metadata and transcript links. Only ADMIN/assigned advisor see department recommendation, notification history, admitted records and Registrar events. |
| POST `/api/applications/{id}/payment` | Owner / ADMIN / assigned advisor before final decision | `{"status":"SIMULATED_PAID"}`. Staff can use `WAIVED`. Amount comes from the program fee. Repeated calls return the existing record. No payment credentials accepted. |
| POST `/api/applications/{id}/transcripts` | Application editor before final decision | `{"education_index":"0","document_id":"42"}`; index is zero-based; file must be this application's TRANSCRIPT. |
| POST `/api/applications/{id}/review-ready` | ADMIN / assigned advisor | `{"due_date":"2027-05-01"}`. Requires submitted application and approved assigned reviewer(s); changes state to IN_REVIEW and queues reviewer emails containing links and due date. |
| POST `/api/applications/{id}/review-reminders` | ADMIN / assigned advisor | Empty object. Incomplete reviews due within seven days or overdue; no repeat within 24 hours. Returns `queued` count. |
| POST `/api/applications/{id}/reviews` | ADMIN / assigned advisor / assigned reviewer | Existing comments, recommendation and review_status contract. Each actor authors only their own row. |
| GET `/api/applications/{id}/staff-contacts` | Authorized staff | IDs, usernames and roles eligible for private communication. |
| GET/POST `/api/applications/{id}/staff-messages` | Authorized staff | POST `recipient_id` and `body`. Reviewers see only messages addressed to/from them and communicate with advisors/admins. Applicants never receive message bodies or endpoint access. |
| POST `/api/applications/{id}/department-decision` | ADMIN / assigned advisor | `{"decision":"RECOMMEND"}` or DENY/DEFER; separate from College final decision; queues College administrator notification. |
| POST `/api/applications/{id}/decision` | ADMIN only | ADMIT/DENY/DEFER, after submission state and a department decision. ADMIT/DENY persist a formal letter and queue email. All final decisions freeze application/document/review edits. |
| GET `/api/applications/{id}/decision-letter` | Owner / authorized staff | Formal letter snapshot and print/mail metadata. |
| GET `/api/applications/{id}/decision-letter.txt` | Same | Downloadable plain text; UI also provides print styling for hard copy. |
| POST `/api/applications/{id}/decision-letter` | ADMIN / assigned advisor | `{"action":"PRINTED"}` or MAILED; records staff assertion of a physical action. |
| POST `/api/applications/{id}/acceptance` | Admitted owner / ADMIN | `{"agreement":"true"}`. Records intent, admitted-student snapshot and simulated Registrar notification in one locked transaction. Duplicate/concurrent calls are idempotent. Requires configured tuition. |
| POST `/api/applications/{id}/notifications/{notificationId}/retry` | ADMIN / assigned advisor | Retry a failed, preview or pending outbox item. Already SMTP_ACCEPTED items are rejected. |
| GET `/api/reports/fields` | ADMIN / ADVISOR | Allowed default/top-level report output fields. |
| GET `/api/reports/applications[.csv]` | ADMIN / ADVISOR | Scoped, complete or projected report. See filters below. |
| GET `/api/reports/analytics` | ADMIN / ADVISOR | `total` and grouped counts by program, degree level, ethnicity, residence, gender, campus, prior degree, prior UA degree, term, status, decision, department decision and intent. |
| GET `/api/help` | Authenticated | Applicant/staff/privacy/support help. |
| GET/POST `/api/support/tickets` | Authenticated | User sees own tickets; IT/admin see all. POST `body`. |
| POST `/api/support/tickets/{id}` | ADMIN / IT | `response`, marks resolved. |
| GET `/api/scholarships` | Authenticated (excluding invitation-only letter logins) | Search scholarships (`q`, `award_year`, `college`, `frequency`, `status`, `min_amount`, `max_amount`, `open_only`, `mine`, `panel_only`). Rejects unknown filter keys. |
| GET `/api/scholarships/years` | ADMIN / ADVISOR / SPONSOR / DONOR | Annual scholarship summary grouped by `award_year` (`total_scholarships`, `open_scholarships`, `closed_scholarships`, `archived_scholarships`, `total_award_slots`, `awarded_slots`, `remaining_slots`, `total_funding`). |
| GET `/api/scholarships/{id}` | Authenticated (excluding invitation-only letter logins) | Full scholarship offering, annual capacity, custom form fields, and `can_edit` / `can_customize_form` flags. |
| POST `/api/scholarships` | ADMIN / ADVISOR / SPONSOR / DONOR | Creates a scholarship with name, description, selection requirements, contact name/info, amount, disbursement requirements, frequency (`ONE_TIME`, `SEMESTER`, `ANNUAL`, `MULTI_YEAR`), comments, `award_year`, `max_awards`, `deadline`, `college` (default `Engineering`), and `status` (`OPEN`, `CLOSED`, `ARCHIVED`). |
| PUT `/api/scholarships/{id}` | ADMIN / ADVISOR / creator SPONSOR or DONOR | Updates scholarship details and annual capacity (`max_awards` cannot drop below `awarded_count`). |
| GET `/api/scholarships/{id}/form` | Authenticated (excluding invitation-only letter logins) | Reads customized online scholarship form (`custom_instructions`, `required_documents`, `question_definitions`). |
| PUT `/api/scholarships/{id}/form` | ADMIN / ADVISOR | College of Engineering customization of `custom_instructions`, `required_documents`, and typed/conditional `question_definitions`. |
| POST `/api/scholarships/{id}/apply` | STUDENT / APPLICANT | Creates or returns an existing `IN_PROCESS` scholarship application draft when `OPEN`, before deadline, and with remaining awards. |
| GET `/api/scholarships/my-applications` | STUDENT / APPLICANT | Lists the current applicant's scholarship applications. |
| GET `/api/scholarships/{id}/applications` | ADMIN / ADVISOR / designated panel member | Lists scholarship applications for review (never exposed to donors/sponsors; `REVIEWER` panelists see only submitted/decided rows) along with panel evaluation summaries. |
| GET/POST `/api/scholarship-applications/{appId}` | Owner / ADMIN / ADVISOR (and designated panel member GET for submitted apps) | Reads or saves draft fields (`full_name`, `email`, `major`, `gpa`, `requires_funding`, `statement`, `documents`, `answers`) before an award decision. |
| POST `/api/scholarship-applications/{appId}/submit` | Owner (STUDENT / APPLICANT) | Validates required core fields, customized `question_definitions`, and required document details, then atomically transitions `IN_PROCESS` → `SUBMITTED`. |
| GET `/api/scholarships/panel-candidates` | ADMIN / ADVISOR | Lists approved `ADMIN`, `ADVISOR`, and `REVIEWER` accounts eligible for scholarship review panel assignment. |
| GET/POST `/api/scholarships/{id}/panel` | View: ADMIN / ADVISOR / panel member; Assign: ADMIN / ADVISOR | Views or assigns designated review panel members (`account_id`, `panel_role`: `CHAIR` or `MEMBER`). |
| DELETE `/api/scholarships/{id}/panel/{accountId}` | ADMIN / ADVISOR | Removes a member from the scholarship's designated review panel. |
| GET/POST `/api/scholarship-applications/{appId}/panel-reviews` | View: ADMIN / ADVISOR / panel member; Post: designated panel member | Views vote summary and evaluations, or records a panel evaluation (`recommendation`: `SELECT`, `ALTERNATE`, `DO_NOT_SELECT`; optional `score` 1–100; `comments`) on a submitted application. |
| POST `/api/scholarships/{id}/final-selection` | Designated panel (or CHAIR/ADMIN when chair exists; ADMIN/ADVISOR when no panel) | Batch final selection (`selected_application_ids`, optional `finalize_remaining`, `decision_rationale`) marking recipients `AWARDED`, atomically updating `awarded_count <= max_awards`, and preventing reversal of already disbursed awards. |
| POST `/api/scholarship-applications/{appId}/decision` | Designated panel (or CHAIR/ADMIN when chair exists; ADMIN/ADVISOR when no panel) | Records `AWARDED` or `NOT_SELECTED` (with optional `decision_rationale`) on a single submitted application, atomically enforcing `max_awards`. |
| POST `/api/scholarship-applications/{appId}/disbursement` | ADMIN / ADVISOR | Tracks recipient fund disbursement readiness (`disbursement_status`: `PENDING_DISBURSEMENT`, `AUTHORIZED`, `DISBURSED`, `ON_HOLD`; optional `disbursement_reference`, `disbursement_notes`) on `AWARDED` recipients. |
| GET `/api/scholarships/disbursement-report[.csv]` | ADMIN / ADVISOR | Generates filtered JSON or CSV fund disbursement reports (`scholarship_id`, `award_year`, `college`, `frequency`, `disbursement_status`) for selected `AWARDED` recipients, including NetIDs, installment guidance, disbursement requirements, and totals. |
| GET `/api/scholarships/{id}/disbursement-report[.csv]` | ADMIN / ADVISOR | Generates a scholarship-scoped JSON or CSV fund disbursement report; requires at least one `AWARDED` recipient (`400` otherwise). |
| GET/POST `/api/scholarships/prospective-sponsors` | ADMIN / ADVISOR | Lists or registers prospective sponsor/donor contacts (`name`, `email`, `organization`, `notes`). |
| DELETE `/api/scholarships/prospective-sponsors/{id}` | ADMIN / ADVISOR | Removes a prospective sponsor/donor contact. |
| GET `/api/scholarships/communications` | ADMIN / ADVISOR / SPONSOR / DONOR | Lists sponsor communications (`CYCLE_DATES`, `APPLICANT_NOTIFICATION`, `AWARD_REPORT`). Sponsors/donors see only messages addressed to their account/email. |
| POST `/api/scholarships/communications/cycle-dates` | ADMIN / ADVISOR | Queues academic year key dates and deadlines (`award_year`, `application_open_date`, `application_deadline`, optional `award_notification_date`) to `CURRENT`, `PROSPECTIVE`, or `BOTH` audiences plus optional `additional_recipients`. |
| POST `/api/scholarships/{id}/sponsor-communications` | ADMIN / ADVISOR | Queues an `APPLICANT_NOTIFICATION` or `AWARD_REPORT` (requires `awarded_count > 0`) for the scholarship's sponsor(s). Applicant submissions also automatically queue an `APPLICANT_NOTIFICATION` when the scholarship has a valid sponsor email. |
| POST `/api/scholarships/communications/{commId}/retry` | ADMIN / ADVISOR | Retries a failed, preview, or pending sponsor communication. `SMTP_ACCEPTED` items are rejected. |

## Reports and filters

`report_type` accepts CURRENT (submitted/in review), STATUS, TAILORED, ACCEPTED, DENIED_DEFERRED or PENDING. Outcome categories are mutually exclusive and partition submitted/in-review applications by precedence: unsubmitted `IN_PROCESS` drafts are excluded from CURRENT, ACCEPTED, DENIED_DEFERRED and PENDING; intent/final College `decision` overrides `department_decision` (`ADMIT` or `intent` → ACCEPTED; `DENY`/`DEFER` → DENIED_DEFERRED); when College `decision` is `UNDECIDED`, `department_decision` determines ACCEPTED (`RECOMMEND`) or DENIED_DEFERRED (`DENY`/`DEFER`); submitted/in-review applications that remain `UNDECIDED` for both belong to PENDING. The decision fields remain separate in outputs so their meaning can be distinguished.

`columns=id,applicant_name,education,payment,reference_contacts,details` selects output columns. Defaults include all required personal, education, reference, supplemental, supporting-file metadata, payment and lifecycle fields. Nested values serialize as JSON cells in CSV; uploaded binary bytes and confidential recommendation-letter/review bodies are excluded. `details` includes applicant-supplied answers, not internal staff records. Formula-like CSV cells receive a leading apostrophe.

Existing filters `program`, `applicant`, `gender`, `residence`, `campus`, `term`, `status`, `decision` remain available. `decision=RECOMMEND` selects the department recommendation; `decision=ADMIT` selects College admission; `decision=INTENT_TO_MATRICULATE` selects intent. Pending/In Progress aliases normalize to IN_PROCESS.

Additional filters use any known field or explicit nested path: `citizenship__eq=US`, `education.gpa__gte=3.5`, `education.university__contains=Arizona`, `answers.funding__eq=true`, `details.custom_field__exists=true`, `payment.status__eq=WAIVED`. Operators: contains (default), eq, numeric gte/lte and exists. Lists match any member. Explicit details/answers paths support arbitrary submitted/program-specific field names; unknown unqualified fields are rejected. `limit` (1–1,000,000) and `offset` paginate returned matching rows. Filtering/projection happens after role scope, so neither changes permission boundaries. Large arbitrary JSON filtering still executes in application memory; production-sized workloads need further profiling/database design.

## Data and event semantics

`applications.campus` and `.term` snapshot the selected offering when the draft is created. Changing the catalog does not rewrite choices in existing applications. Migration backfills missing values once. Applications store `department_decision`, College `decision`, `intent` and `accepted_at` separately. Intent is not written into College decision or the IN_PROCESS/SUBMITTED/IN_REVIEW progress field.

Education indexes refer to saved education order. Editing education clears old associations; one education record uses its first uploaded transcript at submission, while multiple records require an explicit association per record. Deleting/replacing an uploaded transcript removes its associations. Accepted records snapshot both education and transcript metadata; actual transcript bytes stay in the frozen application document rows.

Outbox rows are inserted in the business transaction. A separate transaction attempts mail only after commit; rollback produces no email. Status is PREVIEW (unsent), SMTP_ACCEPTED, FAILED or PENDING. Attempts and safe failure codes persist. This is durable at-least-once administration, not a promise of exactly-once SMTP delivery across a crash; review pending items before retry.

Admitted records contain a personal/education snapshot, ethnicity, NetID (real supplied or explicitly synthetic), program/campus/term, tuition per credit and creation timestamp. Registrar records are persisted simulation events and make no university network calls.
