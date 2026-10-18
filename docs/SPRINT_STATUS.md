# Sprint 2 implementation and Jira traceability — v0.2.0

Grounding: supplied Sprint 1/2 screenshots, full SXFT8 board PDF and UA-GDAS ConOps/Requirements. Full individual Jira acceptance descriptions were not supplied; this is a mapping to visible story titles and the requirements, not an automatic Jira completion claim. No Jira status was changed.

| Sprint 2 issue | Implemented in v0.2 | Verification / remaining acceptance |
|---|---|---|
| SXFT8-38 Approve and enable pending accounts | Pending defaults, admin approval, lock/unlock and disabled-session checks | Existing login tests; manual demo |
| SXFT8-39 Role-based access | Ownership, assigned-program advisors, assigned-application read-only reviewers, staff-only letters/previews, IT/reference denial | Cross-role/object tests; reviewer assignment UI belongs to later workflow |
| SXFT8-40 Status and messages | Draft/submitted status, original submission date, applicant-visible event log, admin/advisor in-app messages and letter receipt | Submission/amendment and DOM integration checks; later review/decision lifecycle still pending |
| SXFT8-41 Secure recommendation invitation | Saved references, random hashed seven-day code/login, staff-only one-time simulated-mail preview, reissue revocation, one-use portal | Expiry/replay/portal/confidentiality tests; real email delivery not configured |
| SXFT8-12 Change password | Both security answers, five-attempt recovery lockout, all tracked sessions invalidated | Recovery and session invalidation tests |
| SXFT8-13 Update user information | Admin profile/NetID/role/approval edits, password reset and unlock | Account/role tests and DOM approval; demo checklist |
| SXFT8-14 Student Application GUI | Personal data, repeating education/references, conditional supplemental/English fields, documents, campus/term, fee simulation, checklist and submit | Full-submit and incomplete-submit tests; DOM workflow |
| SXFT8-15 Modify application | Draft/submitted amendments before final decision, version conflicts, preserved submitted_at, complete-amendment validation | Stale-write/rollback/post-submit tests |
| SXFT8-16 Create degree program | Admin/advisor create, automatic creator-advisor assignment, questions/fee/deadline/requirements and multiple offerings | Program/permission tests; team review of program-field acceptance |
| SXFT8-17 Modify degree program | Admin or assigned advisor edit; existing applications keep snapshots | Assigned-program and snapshot tests |
| SXFT8-19 View graduate degrees | Catalog, requirements, descriptions, contact, fees and offered campus/term selection | DOM catalog/create flow; human browser checks |
| SXFT8-25 Store application | File-backed H2, education/reference relations, document BLOBs, versions, snapshots/receipts/timestamps | Persistence/upgrade tests; restart demo |
| SXFT8-26 Store degree programs | Relational program/offerings/advisor tables; idempotent legacy offering backfill | Program and upgrade tests |

The letter submission screen is included to make the invitation workflow demonstrable. This does not close the later reviewer-interface/scoring stories or claim their acceptance.

## Sprint 1 carry-forward

- SXFT8-10/11/24: existing account creation/login/storage retained and regression-tested.
- SXFT8-33/34: Java architecture and relational model expanded.
- SXFT8-35: Maven/JUnit/CI verification retained.
- SXFT8-36: three emulated programs/bootstrap admin retained; tests create representative role/application data without adding fictional applicant records to the user's live database.
- SXFT8-37: this mapping and TEST_RESULTS provide traceability/evidence.
- SXFT8-31/32: scope/state design decisions are documented; instructor/team approval is still pending.

## Acceptance limits

Real payment/email is explicitly simulated. Subsequent review, committee communications, scoring, decisions, matriculation and reports are later-sprint work. Do not label all lifecycle stories complete based on this build. Run DEMO_CHECKLIST and compare the actual issue acceptance criteria before closing individual issues.
