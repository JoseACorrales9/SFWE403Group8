# Sprint 2 demonstration and acceptance checklist

Use fictional information. Take your own screenshots for Jira as each workflow succeeds. Keep invitation codes/passwords out of screenshots and comments.

1. **Upgrade:** stop v0.1, back up data, copy data into the new project, launch v0.2. Existing admin/student login and saved notes should remain.
2. **Program administration:** admin edits an emulated program, adds a second Campus | Term offering and two supplemental question lines. Save and browse the updated catalog.
3. **Advisor permissions:** create/approve an ADVISOR account, assign one program as admin, then sign in as advisor. It should manage that program's applications and its own newly created programs, but not another program's applications. Removing the assignment should revoke access.
4. **Structured draft:** as student, start an offered campus/term application; fill personal fields, add an education row and three references with distinct emails, then save. Refresh/restart and check the records.
5. **Validation:** attempt Submit before uploading/paying. It should show missing items and leave status IN_PROCESS.
6. **Documents:** upload a transcript linked to each education row and a CV. Type or upload a personal statement. Try an unsupported file and a file above 10 MB: both should be rejected. Verify a different applicant cannot download your file.
7. **Conditional fields:** select International applicant = Yes. A test month, score and proof file are required; sponsor/TA/RA/funding Yes answers require their related details. Select No when not applicable.
8. **Fee:** select Record simulated payment and confirm the no-charge message. Check the SIM receipt. No card information should be requested.
9. **Submit/amend:** finish the checklist, submit, record the submission date, edit a phone number and save. Status remains SUBMITTED and the original date remains. Incomplete changes must be rejected.
10. **Stale write:** open the same application in two tabs. Save one, then try to save the old copy. It should report a conflict and ask you to reload. Copy unsaved work before reloading.
11. **Request reference:** student requests an invitation beside a saved reference. The student must NOT see the authorization code.
12. **Simulated email:** admin/assigned advisor opens the application, selects Open one-time simulated email previews, and copies the login/code. The preview is consumed; restarting also clears previews. Reissue if necessary.
13. **Reference submission:** in a separate/private browser, visit /#reference, verify that login/code, then submit typed text OR a PDF/Word letter. Reusing the code must fail. Admin/advisor can read the submitted letter; the student sees receipt status only.
14. **Messages:** admin/advisor writes an applicant-visible message. Student sees it in Status messages. Confidential letter content must not be pasted there.
15. **Account regression:** pending users cannot log in; five bad passwords lock access; admin unlock works; two-answer recovery changes the password and invalidates old sessions.
16. **Browser acceptance:** check keyboard navigation, readable error messages and layouts at phone/tablet/desktop widths in the team's browsers.

Suggested Jira evidence: one functional screenshot, one negative/permission case and the relevant test name(s) from TEST_RESULTS for each story. Record actual effort separately; no historical sprint dates or completion status were changed by this update.
