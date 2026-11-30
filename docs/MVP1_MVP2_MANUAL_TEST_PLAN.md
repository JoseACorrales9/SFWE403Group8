> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# MVP 1 / MVP 2 manual acceptance test plan

Use fictional applicant and recommender information. Do not use real student records, personal documents, or real passwords. These checks are for the local course prototype.

## Setup

1. Start the application from the project root with the configured bootstrap administrator.
2. Confirm the administrator and approved student accounts can sign in.
3. Create an approved ADVISOR and REVIEWER account through the administrator interface.
4. Assign the advisor to a program and the reviewer to an application.
5. Create at least two student applications with different program, campus, term, gender and legal-residence values.

## MVP 1 regression checks

- Register a student; verify the account remains pending until approved.
- Verify pending and rejected accounts cannot sign in or access protected endpoints.
- Sign in, sign out, and verify the five-attempt lockout behavior.
- Recover a password using both security answers.
- Update student contact information; verify role and approval cannot be changed through the student profile endpoint.
- Create a graduate program as an administrator.
- Edit an existing program as an administrator and as its assigned advisor.
- Browse the program catalog as a student.
- Create a student application, save a draft, refresh, and verify the saved fields persist.
- Modify an application while its decision is UNDECIDED; verify editing is blocked after a final decision.

## MVP 2 filtering checks

- As a student, filter applications and confirm only that student's applications are returned.
- As an administrator, filter by each field: program, applicant name, gender, legal residence, campus, term, status and decision.
- Combine multiple filters and confirm all conditions are applied.
- As an advisor, verify results are restricted to applications in assigned programs.
- As a reviewer, verify results are restricted to assigned applications.
- Verify IT and REFERENCE accounts cannot access application search.

## MVP 2 reporting checks

- As an administrator, open Reports and generate the Degree Applicant Status Report.
- Generate the Current Degree Applicants Report and verify IN_PROCESS records are excluded.
- Apply term, campus, status, decision and other supported filters.
- Download the CSV and open it in a spreadsheet application; verify headers, quoting, commas, quotes and line breaks.
- As an advisor, verify the report contains only applications in assigned programs.
- Verify students, reviewers, IT and references cannot access reports.

## MVP 2 recommendation upload checks

- Issue a recommendation invitation in preview mode for a fictional email and confirm the preview clearly states that no email was sent.
- Sign in using the generated reference login and authorization code.
- Submit a typed letter; verify the invitation is consumed and cannot be reused.
- Issue a second invitation and upload a valid PDF; verify the staff letter list shows the file and the download returns the same bytes.
- Repeat with valid DOC and DOCX samples.
- Attempt a file with an unsupported extension, mismatched signature, empty file and file larger than 10 MB; verify each is rejected without consuming the invitation.
- Verify an expired, resent or already-used invitation cannot submit.
- Verify a reviewer/advisor/admin assigned to the application can download the file, while an unrelated account cannot.

## Release / Jira evidence

- Capture the Jira issue key, current status, story points, fix version, assignee and pull request link for each story.
- Mark a story Done only after its acceptance criteria are verified and its code is merged.
- Record any failed check as a defect or remaining backlog item rather than treating it as completed.

