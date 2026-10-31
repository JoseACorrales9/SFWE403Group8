# SXFT8-31: graduate admissions versus scholarship scope

Status: proposed decision, ready for team/instructor review. Approval has not been obtained, and the supplied requirements have not been modified.

## Recommended decision

UA-GDAS implements graduate degree admissions: program templates; applicant accounts and applications; documents and references; review and recommendations; Graduate College decisions; acceptance/matriculation; and admissions reporting. University integrations are emulated for this course.

Scholarship awards, donor/sponsor management, scholarship matching, award selection, disbursement reports, payments to awardees and financial-aid integration are outside this implementation unless separately approved through a change request. Preserve the applicant funding/tuition-scholarship questions: those are admissions questions and do not create a scholarship-award subsystem.

This interpretation follows the project overview and objectives (sections 2–5, pages 4–5), application management and architecture (7.5–8.1, pages 10–11), and detailed graduate admissions requirements (9.1–9.6, pages 17–32) in the supplied version 1.0 ConOps, dated September 1, 2026. Section 7.5 explicitly calls for emulating accepted-student university records.

## Proposed requirements corrections

These are proposed changes for approval, not an assertion that conflicting requirements may already be discarded.

| Source section (PDF page) | Proposed correction / disposition |
|---|---|
| 8.1.1 (11) | Rename Scholarship Forms to Graduate Degree Application Forms; use Graduate College and authorized degree program advisors as actors. |
| 8.1.1.1 (11) | Replace management of annual scholarship awards with management of graduate programs and their offered terms. |
| 8.1.1.2 (11) | Replace scholarship search with graduate degree program search. |
| 8.1.2.2 (11) | Replace scholarship applicant with graduate degree applicant; enforce record access permissions. |
| 8.3.1 (12) | Replace the donor-created scholarship form with the program-template fields in 9.1.7. Remove award amounts, donors and disbursement requirements from this scope. |
| 8.4.2 (12) | Defer donor/sponsor communications to a separately approved scholarship change request. Do not confuse these with an applicant's academic sponsor. |
| 8.4.3 (13) | Notify assigned graduate admissions reviewers about applications for their authorized degree programs. |
| 8.5.1 (13) | Replace scholarship administrators/reviewers with authorized graduate admissions administrators/reviewers. |
| 8.5.2–8.5.3 (13) | Express screening/matching in terms of graduate program requirements. Obtain explicit policy before implementing automatic exclusion or eligibility rules. |
| 8.5.6 (13) | Replace Final Award Selection with admissions recommendation/final Graduate College decision; confirm reviewer versus college decision authority. |
| 8.6.1–8.6.2 (14) | Defer disbursement reporting, scholarship payments and financial-aid integration. Application-fee recording/simulation is distinct and remains an admissions concern. |
| 9.1.6 (18) | Replace previously submitted scholarship applications with previously submitted graduate degree applications; retain the pre-final-decision constraint. |
| 9.1.11 (20) | Rename to Filter Graduate Degree Applications for Viewing; preserve the listed filters and restrict records by role/assignment. |

The existing ARCHITECTURE.md mentions scholarship issues SXFT8-64 through SXFT8-67. Their descriptions were not supplied in this request. Preserve them on the board as unresolved scope items; do not delete or mark them complete based on this proposal.

## Separate decisions that remain open

- Application status vocabulary differs across 9.1.11, 9.1.12, 9.2.3 and 9.6.1. The current implementation uses IN_PROCESS, SUBMITTED, IN_REVIEW with a separate decision. SXFT8-32 still owns approval of this model.
- A deferral may be nonfinal, but the current draft-save endpoint blocks every non-UNDECIDED decision. Do not claim submitted/decided editing is complete.
- Section 9.5.1 asks for resident/nonresident cost per credit; 9.1.7 asks for an application fee. They are different values. This patch implements the application fee and does not substitute it for tuition.
- For new programs, this patch delegates advisor creation by an administrator-maintained college allowlist. Creation assigns that advisor to the new program; existing-program editing requires an explicit program assignment. This is an implementation policy proposed to satisfy “specific degree program advisors,” not wording explicitly prescribed by the ConOps.

## Closure evidence and approval record

The source discrepancy and proposed changes are documented, and the patch contains no donor/award/disbursement workflow. Funding questions remain present. These checks establish consistency with the proposed scope, not instructor approval.

| Decision owner | Recorded decision | Date |
|---|---|---|
| Team lead | Pending | Pending |
| Instructor / authorized requirements owner | Pending | Pending |

Close SXFT8-31 only after recording the accepted scope, affected requirements/change request, and disposition of scholarship board items. No approval or Jira status change has been performed here.
