# Requirements implementation status — November 29, 2026

Base: GitHub `JoseACorrales9/SFWE403Group8`, main commit `553aa7aa434f3fc9174eaa9574b9dc3b6a4406b6`. Authority: the supplied revision 1.0 requirements PDF, detailed section 9, and the attached November 29 review. Source code, runnable JAR, regression tests and operating instructions are delivered together. No GitHub changes have been pushed.

“Implemented” below describes executable behavior in this project. It is not a claim of stakeholder acceptance, production certification, actual SMTP inbox delivery or physical mailing. The final check results are recorded in DELIVERY_TEST_RESULTS.md.

## Partial and missing section 9 capabilities

| Requirement(s) | Delivered implementation | Evidence / remaining acceptance |
|---|---|---|
| 9.1.4, 9.2.2 | Account management includes NetID, contact updates, approval/lockout handling and retirement. Authorized IT manages ordinary accounts. Only ADMIN changes roles or manages privileged accounts, preserving the explicit rule in 9.2.1. | RoleAccessTests, LifecycleTests; production account administration policy remains operational. |
| 9.1.5, 9.2.3 | Dedicated simulated payment record (fee, currency, status, reference, actor/time); education transcript associations; application campus/term snapshots. Applicant edit UI and payment/transcript controls. | LifecycleTests, BackendFoundationTests, migration/reopen test, input-forms DOM and live workflow. No card collection or real payment provider. Payment is not a submission gate because none is specified. |
| 9.1.7 | Advisor program creation with automatic creator assignment; later edits remain program-scoped. | RoleAccessTests. |
| 9.1.9 | ADMIN and assigned advisor author their own confidential reviews in addition to assigned reviewers. Staff review rows appear in progress results. | RoleAccessTests, existing reviewer isolation tests. |
| 9.1.10 | Full catalog metadata for authenticated roles; complete other requirements and structured questions displayed. Edit controls only for authorized programs. | BackendFoundationTests and role tests. Invitation-only recommendation credentials retain their restricted letter-only session. |
| 9.1.11–9.1.12 | Intent-to-matriculate and department recommendation filters, report types, selectable columns, online results and matching CSV. | LifecycleTests; live report controls. |
| 9.2.7 | Validated arbitrary application field paths, nested education/reference/supplemental/payment paths, exact/contains/numeric/existence predicates and paging. Unknown unqualified filters rejected. | LifecycleTests and ScaleTests. In-memory JSON filtering is disclosed for production sizing. |
| 9.3.3 | Private two-way reviewer/advisor/admin conversation with scoped recipients, separate storage and email notification links. | LifecycleTests verifies no applicant-message leakage. |
| 9.4.1 | Assigned advisors edit application drafts/submitted data and supporting documents until final decision. | RoleAccessTests, BackendFoundationTests. |
| 9.4.3 | Applicant messages and clarification requests queue emails, retaining portal correspondence. | ApplicantDashboardTests, LifecycleTests, preview delivery check. Real SMTP delivery remains unverified. |
| 9.4.4 | Due dates and ready-for-review notifications containing direct/assigned-list links, tied to approved assigned reviewers. | LifecycleTests. |
| 9.4.5 | Department RECOMMEND/DENY/DEFER recorded separately; College administrators notified by outbox email; UI action provided. | LifecycleTests and live workflow. |
| 9.4.6 | Due dates in review progress; reminders target incomplete reviews due within seven days or overdue, with 24-hour cooldown. | LifecycleTests. Reminders are explicitly staff-triggered, not scheduled. |
| 9.5.2 | Program-specific immutable formal acceptance/rejection letter, email, printable hard copy, downloadable text and print/mail timestamp actions. | LifecycleTests and live workflow. Staff must perform actual printing/mailing; SMTP acceptance is not inbox delivery. |
| 9.5.3 | Applicant explicit agreement, Intent to Matriculate and acceptance timestamp. | LifecycleTests includes duplicate/concurrent acceptance and missing-tuition rollback. |
| 9.5.4 | Persisted simulated Registrar notification, atomically created with acceptance. | LifecycleTests and persistence test; no real Registrar connection. |
| 9.5.5 | Admitted-student record with personal/education/transcript/ethnicity snapshot, NetID, offering, tuition/credit and creation time. | LifecycleTests and persistence test. Missing NetID uses a clearly synthetic identifier, not a claimed university identity. |
| 9.6.1–9.6.5 | Full and tailored report projections; current/status/accepted/denied-deferred/pending types, all required applicant detail groups, scoped advisor access, JSON/CSV parity. | LifecycleTests, existing dashboard reporting and live controls. Confidential internal content and document bytes are excluded from general reports. |
| 9.6.6 | Chart-ready comparison API plus accessible graphical meters and exact count tables for degree/program, demographics, residence, campus, prior degree/UA degree, term, progress, College/department decision and intent. | LifecycleTests, ScaleTests and live DOM chart construction. Visual/device acceptance remains open. |
| 9.7.1 | Responsive styles retained, printable output, documented offline administrator database access. | DOM/HTTP checks; real cross-browser/device acceptance is not established in this environment. |
| 9.7.2 | Batched role-scoped context/payment/document reads replace per-application context queries; indexes and result paging; concurrent 2,000-application check. | ScaleTests. Local evidence does not establish an unlimited production capacity or multi-instance support. |
| 9.7.3–9.7.4 | Existing security retained; protected new routes, privileged-IT limits, secure-cookie/TLS deployment profile, AES H2 profile and documented database/backup/privacy procedures. | Regression/CSRF tests; local TLS test is documented separately. Actual certificate deployment, university FERPA/privacy policy acceptance and operational security review remain external work. |
| 9.7.9 | In-app role guidance, ticket creation, owner-only ticket access, staff responses, launch and operating instructions. | LifecycleTests and live workflow. Stakeholder training/usability sign-off remains open. |

Previously met requirements (9.1.1–9.1.3, 9.1.6, 9.1.8, 9.1.13, 9.2.1, 9.2.4–9.2.6, 9.2.8, 9.3.1–9.3.2, 9.4.2, 9.5.1, 9.7.5–9.7.8) remain covered by the existing suite with permission expectations updated where the source review identified a mismatch. Existing ownership, confidential letters, reviewer assignment and invitation credential restrictions remain enforced.

## Section 8 scholarship implementation status

| Requirement(s) | Delivered implementation | Evidence / remaining acceptance |
|---|---|---|
| 8.1.1 | College of Engineering (`ADMIN`/`ADVISOR`) creates scholarships and customizes online scholarship application forms (`custom_instructions`, `required_documents`, typed/conditional `question_definitions`); applicants complete and submit online drafts. | `ScholarshipTests`, `ScholarshipService`, `ScholarshipController`, `admissions.js`. |
| 8.1.1.1 | Scholarships store `award_year`, `max_awards`, `awarded_count`, `deadline`, and `status` (`OPEN`/`CLOSED`/`ARCHIVED`); `/api/scholarships/years` aggregates annual totals and `AWARDED` decisions enforce slot capacity atomically. | `ScholarshipTests` (`GET /api/scholarships/years`, `PUT /api/scholarships/{id}`, award capacity enforcement). |
| 8.1.1.2 | Authenticated non-invitation users search scholarships via `GET /api/scholarships` (`q`, `award_year`, `college`, `frequency`, `status`, `min_amount`, `max_amount`, `open_only`, `mine`), rejecting unknown filter keys. | `ScholarshipTests` and Scholarships search UI in `admissions.js`. |
| 8.3.1 | Approved `DONOR` and `SPONSOR` roles (alongside `ADMIN`/`ADVISOR`) create and maintain their own scholarships with name, description/requirements, recipient selection requirements, point of contact and contact info, amount, disbursement requirements, frequency (`ONE_TIME`/`SEMESTER`/`ANNUAL`/`MULTI_YEAR`), and comments. | `ScholarshipTests` (creation, validation, creator ownership, privacy isolation from applicant PII). |
| 8.4.2 | Durable sponsor/donor outbox communications (`scholarship_sponsor_communications`) and `prospective_sponsors` directory support academic year key dates/deadlines (`CYCLE_DATES`), applicant notifications (`APPLICANT_NOTIFICATION`, automatic on submission and staff-triggered), and post-award reports (`AWARD_REPORT`) to current and prospective sponsors/donors, plus retry and scoped sponsor inbox views. | `ScholarshipTests`, `ScholarshipCommunicationService`, `NotificationDelivery`, `admissions.js`. |

## Remaining Section 8 disposition

While `8.1.1`–`8.1.1.2`, `8.3.1`, and `8.4.2` are implemented alongside the graduate-admissions lifecycle in section 9, other section 8 clauses — automatic scholarship eligibility matching/final award panel selection (`8.5.3`, `8.5.6`), fund disbursement reports (`8.6.1`), and financial aid integration (`8.6.2`) — remain outside the current implementation and require stakeholder disposition. Reviewer clarification remains advisor-mediated via private staff communication; no direct reviewer email channel to applicants was introduced. Reviewer recommendation is the rating, with DO_NOT_RECOMMEND mapped to the PDF's Deny; no unrequested numeric rubric was invented. Live university/financial integrations remain explicitly deferred; simulated Registrar notification is implemented.

## Deployment / acceptance boundary

The ZIP closes the identified graduate-admissions implementation gaps but cannot complete real-world deployment activities by code alone. Do not describe real SMTP delivery, multi-device visual testing, physical mailing, FERPA certification or approved institutional policies as verified. The default remains a local, fictional-data, preview-email course prototype. See OPERATIONS.md for concrete setup and acceptance procedures.
