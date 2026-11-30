> Historical snapshot from the GitHub base. For this delivery, use [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md), [LIFECYCLE_API.md](LIFECYCLE_API.md) and [DELIVERY_TEST_RESULTS.md](DELIVERY_TEST_RESULTS.md); older counts and permission statements below may be superseded.

# GDAS-027 / SXFT8-41: secure recommendation invitations

Implemented from the supplied story and acceptance criteria. The full text of requirements 9.1.13 and 9.4.2 was not available; the policy assumptions below require stakeholder confirmation.

## Use the workflow

1. Sign in as ADMIN or an ADVISOR assigned to the application's program. Open Applications > Recommendation invitations.
2. Supply the recommender's email, request details and recommendation deadline. Issuance creates a unique login for this application and a random authorization code.
3. In default preview mode, the complete email appears once and no email is sent. For actual delivery, configure SMTP below. Delivery history remains visible after navigating away; codes and email bodies cannot be retrieved from history.
4. The recommender opens the email's submission link and enters its login name and authorization code. The page displays applicant/program, request details, deadline and code expiry. Submit the plain-text letter; successful submission signs out and consumes the invitation.
5. To replace a lost or expired code, choose Resend invitation. The same login gets a new code and expiry. Old codes and existing sessions lose access even if sending the replacement fails. Submitted invitations cannot be resent.

Students contact their advisor for invitations. Reviewers, IT and students cannot issue, list or resend them. Advisor access is restricted to assigned programs, enforced in the backend independently of UI controls.

## Email configuration

Set these environment variables before starting the application:

| Variable | Meaning / default |
|---|---|
| `GDAS_MAIL_MODE` | `preview` by default; use `smtp` to send |
| `GDAS_MAIL_FROM` | Sender address authorized by the SMTP server; default `noreply@example.test` |
| `GDAS_PUBLIC_BASE_URL` | Recipient-accessible HTTPS origin; default `http://localhost:8080` for local demonstration |
| `GDAS_SMTP_HOST` | SMTP server hostname; no default server |
| `GDAS_SMTP_PORT` | Default `587` |
| `GDAS_SMTP_USERNAME` | SMTP username |
| `GDAS_SMTP_PASSWORD` | SMTP password; do not commit it |
| `GDAS_SMTP_AUTH` | Default `true` |
| `GDAS_SMTP_STARTTLS` | Default `true`; enables and requires STARTTLS |

SMTP connections, reads and writes have five-second timeouts. The public base URL must be an HTTPS origin with no path, credentials, query or fragment; local HTTP origins are accepted for demonstration. The current server binds to loopback. External recipients need an approved HTTPS deployment/reverse proxy and a matching public origin; localhost links work only on the machine running the application. This change does not deploy that infrastructure.

Delivery states:

| State | Meaning |
|---|---|
| `PENDING` | Credentials and attempt committed; send outcome is not yet confirmed |
| `PREVIEW` | Local preview only; no email sent |
| `SMTP_ACCEPTED` | SMTP server accepted the message; inbox delivery is not confirmed |
| `FAILED` | Missing mail configuration or a send exception; history stores a generic error code |

Attempts retain the requesting staff ID, creation time and completion time. Provider exceptions and plaintext codes are not stored or returned. A crash between committing an attempt, sending mail and recording completion may leave PENDING; manual resend rotates the code and adds a new attempt. There is no automatic retry, bounce/receipt webhook or inbox tracking. Overlapping sends can arrive out of order; only the newest code is valid.

## Security and API

- Each new invitation creates a randomly named, automatically enabled REFERENCE account tied to exactly one invitation/application. Its 256-bit random code is stored only as BCrypt and SHA-256 hashes.
- Code lifetime ends at the earlier of seven days after issuance/resend or the start of the day after the recommendation deadline in America/Phoenix. The email includes both deadline and exact code expiry.
- Authentication checks account approval, lockout, role, expiry and consumption. Authenticated requests recheck those conditions and the session's code version. Resending also clears that invitation account's lockout counters.
- Generated accounts cannot use ordinary password recovery. An admin password edit alone cannot produce a valid invitation code. Advisors resend to replace credentials.
- Submission uses the session's invitation; callers cannot select another application or token. Consumption and letter persistence are atomic. Ordinary legacy reference accounts cannot redeem new invitations.
- The submission URL contains no secret. SMTP responses and invitation lists contain no authorization code; only explicit preview mode returns the email once to authorized issuing staff.
- New tables are additive. Older invitation tokens continue to work with their approved email-matched REFERENCE accounts. Issuing a new invitation for the same application/email expires unused legacy tokens; a submitted invitation cannot be replaced.

| Endpoint | Access / input |
|---|---|
| `GET /api/applications/{id}/invitations` | ADMIN or assigned ADVISOR; safe metadata and delivery history |
| `POST /api/applications/{id}/invitations` | Same authorization; `email`, `instructions`, `deadline` (YYYY-MM-DD) |
| `POST /api/applications/{id}/invitations/{invitationId}/resend` | Same authorization; optional replacement `instructions` and `deadline` |
| `GET /api/reference/invitation` | Generated invitation session; only its request details |
| `POST /api/reference/letters` | Generated invitation session with `body` only; legacy accounts use `token` and `body` |
| `POST /api/reference/letters/upload` | Current generated invitation session; multipart `file` field with PDF/DOC/DOCX, max 10 MB |
| `GET /api/applications/{id}/letters/{letterId}/download` | ADMIN or assigned ADVISOR/REVIEWER; downloads an uploaded file after application-scope authorization |

All mutations require CSRF. Issuance/resend lock the application and reject final decisions; resend/submission lock the invitation to prevent code reuse races. Internal reviewer comments and other applicants' records are not exposed to reference accounts.

## Assumptions requiring stakeholder confirmation

1. ADMIN may issue invitations alongside assigned advisors. Students no longer issue them directly; this replaces the earlier prototype behavior.
2. Authorized issuance enables the scoped account without a separate admin approval step. Possession of emailed credentials authorizes the recipient; separate identity/email verification is not added.
3. The deadline is advisor-entered and independent of the program deadline. Seven days is the maximum code lifetime, including after resend; confirm the desired policy and time zone.
4. One invitation is retained per application and normalized email. Resend preserves its login, replaces the code and may change request details/deadline. Submitted letters cannot be edited or replaced.
5. Final admission decisions prevent new invitations/resends. Already-issued invitations remain usable until consumed or expired. Confirm whether a final decision should also revoke them.
6. Delivery tracking covers local submission outcomes, not inbox receipt. Automatic retries, provider callbacks and template administration require separate work. A recommender can now either type a letter or upload a PDF, DOC, or DOCX file (maximum 10 MB); uploaded files are stored as application-scoped attachments and can be downloaded by authorized administrators, assigned advisors, and assigned reviewers. This upload path is available to current system-issued invitation accounts.

## Verification

`RecommendationInvitationTests` verifies all four acceptance criteria, actual sign-in and session revocation, one-application scope, transaction boundaries during mail failure, hashed storage, legacy replacement, assignment/role denials, invalid inputs, final decisions and CSRF. `InvitationMailerTests` verifies SMTP message construction and safe failure reporting with a mock sender. `invitations.test.cjs` checks staff forms, preview escaping, resend history, invitation login and scoped letter submission using a simulated DOM.

Real SMTP/inbox delivery and full browser rendering have not been exercised. See TEST_RESULTS.md for the recorded automated results.


## File upload increment

Recommendation letters can be submitted as text or as a PDF/DOC/DOCX attachment. The database stores the file bytes and safe metadata in `recommendation_letter_attachments`; the reference invitation is consumed in the same transaction as the letter and attachment. File extension, content type, signature, and 10 MB size limit are checked. Full browser rendering and the new upload/download path still require manual and automated verification.

