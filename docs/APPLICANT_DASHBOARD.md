> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# GDAS-026 / SXFT8-40: application status and messages

The existing application list already enforced ownership and displayed raw status/decision codes. Messages were shown in a notice banner. This increment adds a student landing dashboard, program and response deadlines, structured requests for information and a timestamped message history.

## Applicant flow

STUDENT and legacy APPLICANT accounts land on **My application dashboard** after login. The dashboard lists only the signed-in account's applications. Each card shows the program/term/campus, current state and decision, program deadline, last application update, outstanding information requests with their deadlines, and the latest message. **Status and messages** opens the complete history, including resolved requests. Refresh controls fetch current database values.

Applicants can open their draft while the decision is UNDECIDED. After a final decision, the dashboard offers read-only application viewing. An empty dashboard offers program browsing. Empty message/request sections are explicit; no required documents or tasks are invented from draft fields.

## Canonical terminology

`ApplicationTerminology` centralizes the codes already used by GDAS-013. Backend status/decision validation, generated status messages and dashboard labels use this vocabulary. Reviewer recommendations are a separate internal concept and never determine the displayed admission decision.

| Field | Stored code | Display label |
|---|---|---|
| State | IN_PROCESS | In process |
| State | SUBMITTED | Submitted |
| State | IN_REVIEW | In review |
| Decision | UNDECIDED | Undecided |
| Decision | ADMIT | Admitted |
| Decision | DENY | Denied |
| Decision | DEFER | Deferred |

The GDAS-002 source requirements were not present locally. This work preserves the existing vocabulary and the stakeholder-confirmation notes in RBAC.md; it does not introduce additional lifecycle states or change deferral behavior.

## Information requests and deadlines

An ADMIN or an ADVISOR assigned to the application's program can create requests from **Status and messages**. A request contains instructions (up to 2,000 characters) and an optional response date. Staff mark requests resolved after receiving the requested information. Creation/resolution records include the staff account and timestamp; repeated resolution preserves the original record. Applicants and reviewers cannot create or resolve requests.

Program deadlines come from the current program record. Request deadlines belong to individual requests. Dates are calendar dates; due-today and overdue indicators use America/Phoenix. A program deadline in the past displays **Deadline passed**; an open request past its response date displays **Overdue**. Requests without dates say **No deadline specified**. Resolved requests remain in history and are excluded from the outstanding count.

Assumptions: staff are responsible for marking fulfillment; request instructions describe how the applicant should supply information. This increment does not add uploads, applicant response submission, email/push notifications or new deadline enforcement. Status and message changes appear on refresh/navigation. Final admission decisions do not automatically resolve outstanding information requests.

## API and privacy boundaries

- `GET /api/dashboard`: active STUDENT/APPLICANT only. Ownership comes from the session account; query parameters cannot select another applicant. The explicit response projection excludes draft contents, review comments/recommendations, letters and staff audit IDs.
- `GET /api/applications/{id}/summary`: status, program deadline, requests and messages. Existing ownership/assignment checks apply to direct record access.
- `GET /api/applications/{id}/requests`: authorized record access only.
- `POST /api/applications/{id}/requests`: ADMIN or assigned ADVISOR; JSON fields `body`, optional `due_date` (`YYYY-MM-DD`).
- `POST /api/applications/{id}/requests/{requestId}/resolve`: ADMIN or assigned ADVISOR. The request must belong to the application in the URL.
- `GET /api/applications/{id}/messages`: existing route retained, now with an explicit projection of applicant-facing message fields.

The `messages` table is for applicant-facing correspondence/system messages. Internal reviewer comments remain exclusively in `application_reviews`, with applicant access to review and letter endpoints denied. Dashboard/summary/message queries never join those private tables. Free text is escaped before display.

`application_requests` is created on startup without altering or deleting existing account/application/message data. No historical requests are inferred from old message text.

## Verification

`ApplicantDashboardTests` covers ownership and legacy roles, empty results, current canonical state/decision labels, request dates/resolution/history, deadline boundaries, explicit response fields, denial of private review/letter access, absence of internal text across applicant read routes, assigned-advisor restrictions, invalid inputs, pending/locked accounts and CSRF.

Run Java verification with `mvn verify`. Run the dependency-free UI behavior checks with `node --test src/test/js/dashboard.test.cjs`. The Node tests use a simulated DOM and cover landing navigation, empty/final states, deadline rendering, message ordering/escaping, and staff create/resolve controls. They do not replace manual browser layout/accessibility checks.

