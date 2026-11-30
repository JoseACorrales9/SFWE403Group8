> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# MVP 1 / MVP 2 implementation audit

Date: 2026-10-29  
Project: UA-GDAS, SFWE 403 Group 8

This audit compares the uploaded source package with the MVP feature list discussed for the demonstration and the corresponding functional requirements in the UA-GDAS ConOps. It is a source inspection, not a test report or Jira acceptance decision.

## MVP 1

| Feature | Source inspection | Notes |
|---|---|---|
| Create account | Implemented | Registration, hashed credentials, pending approval |
| User login | Implemented | Spring Security login and five-attempt lockout |
| Change password | Implemented | Two-security-question recovery |
| Update user information | Implemented | Administrator user management and student contact profile |
| Student application GUI | Implemented | Student form, drafts and atomic submission; expanded backend validation and document APIs are now in increment 1, with frontend integration pending |
| Modify student application | Implemented | Owner/admin draft editing until a final decision |
| Create degree program | Implemented | Administrator creation form |
| Modify degree program | Implemented | Administrator and assigned-advisor editing |
| View graduate degrees | Implemented | Catalog displays program details |

## MVP 2

| Feature | Source inspection | Update |
|---|---|---|
| Application reviewer GUI | Implemented | Reviewer assignment, review comments, recommendation and review status |
| Filter applications | Added in this update | Filters by degree, applicant, gender, legal residence, campus, term, status and decision; backend preserves role/ownership boundaries |
| Generate reports | Expanded in this update | Online detailed report, Current Applicants and Status modes, CSV download |
| Upload recommendation letter | Expanded in this update | Typed submission remains available; generated invitees can upload PDF, DOC or DOCX up to 10 MB |

## Important limitations

1. The previous feature list called the filtering story “Filter Specified Scholarships.” The ConOps requirement title uses that phrase, but its description says to filter graduate applications by applicant and application fields. This implementation follows the described application-filter behavior; it does not create a scholarship database or scholarship-matching engine.
2. The report implementation provides filtered application rows and CSV output for the listed filters. It is not a complete implementation of every analytics/reporting capability elsewhere in the ConOps (including every demographic report and graphical analysis).
3. Recommendation file upload is limited to generated invitation accounts. Separate application-scoped APIs now support transcripts, CVs, essays and English evidence; see BACKEND_INCREMENT_1.md.
4. Email preview is the default. Actual SMTP delivery and external recipient access require valid SMTP configuration and a reachable HTTPS deployment.
5. Student applications support draft saves and atomic final submission, with expanded server-side checks; the baseline browser form needs the new API fields and file controls.
6. Historical results below predate the current backend increment. Current automated results are in BACKEND_TEST_RESULTS.md; new UI/browser acceptance remains separate.
7. This package does not update Jira, push commits, merge branches or change issue statuses. The team must review the Jira acceptance criteria and update the remote project separately.

