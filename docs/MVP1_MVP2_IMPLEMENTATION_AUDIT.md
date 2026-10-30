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
| Student application GUI | Implemented | Student form and draft persistence; full submission validation remains outstanding |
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
3. Recommendation file upload is limited to generated invitation accounts. It does not yet support applicant uploads of transcripts, CVs, essays or English proficiency documents.
4. Email preview is the default. Actual SMTP delivery and external recipient access require valid SMTP configuration and a reachable HTTPS deployment.
5. Student applications can be saved as drafts, but student final submission and required-field validation remain outstanding.
6. Existing test results predate this update. Re-run Maven tests, Node UI checks, and manual browser acceptance before treating the new functions as verified.
7. This package does not update Jira, push commits, merge branches or change issue statuses. The team must review the Jira acceptance criteria and update the remote project separately.
