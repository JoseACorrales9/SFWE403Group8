> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# Minimal input UI — November 29, 2026

Run the application using the existing README instructions (`mvn spring-boot:run`) and open http://localhost:8080. No frontend build or additional production dependencies are needed.

- Applicants: Programs → Apply, or Dashboard → Edit application. Enter personal information, add/remove education records and at least three reference contacts, answer supplemental and tailored questions. Save draft accepts incomplete data. Submit displays server validation errors.
- Supporting documents appear below the application editor: choose a category and file, upload, optionally replace a listed file, download or delete. Uploading does not discard unsaved form fields. PDF/DOC/DOCX and backend size/permission checks still apply.
- Staff: View application includes structured data and supporting downloads. Admins and owners can edit until a final decision; assigned advisors/reviewers retain read permissions.
- Program administrators and assigned advisors: Programs → Tuition and requirements. Set resident/nonresident rates, additional document categories, and questions with answer type, choices, requiredness, limits and optional conditions. Create a new program with the existing form first, then configure its requirements.
- Change password uses current/new password and returns to sign-in after success.

Existing draft text is preserved. Structured records can be extended without losing unknown saved fields. Draft saves do not enforce completeness; submission uses the authoritative backend validation. No payment interface is added because payment policy/backend remains outstanding.

## Verification

JavaScript syntax check passed. All 14 existing JavaScript tests passed; the application-start test checks its handoff to the editor separately from the expanded editor's DOM test. A new jsdom check exercises record addition, conditional question visibility, boolean/numeric answer serialization, draft payloads, multipart request construction and upload-list refresh, tuition/question editing and password submission. Run it with `npm install --no-save jsdom` then `node src/test/dom/input-forms.cjs`.

Full browser layout, actual multipart transport, and visual acceptance were not rerun: the available Chromium launcher lacked its binary and browser installation failed. The DOM test uses mocked HTTP responses. The previous package's 70 passing Java tests and real HTTP smoke check remain historical backend evidence; Java source/schema are unchanged by this UI update.

