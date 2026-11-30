package edu.arizona.gdas;

import java.net.URI;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.*;

@Service
public class RecommendationInvitationService {
    private final JdbcTemplate db;
    private final AccessControl access;
    private final PasswordEncoder encoder;
    private final InvitationMailer mailer;
    private final TransactionTemplate transactions;
    private final String submissionLink;
    private static final ZoneId ZONE = ZoneId.of("America/Phoenix");
    private static final String RECOMMENDER_NAME = "recommender_name";
    private record Envelope(long invitationId, long deliveryId, String recipient, String subject, String body) {}

    public RecommendationInvitationService(JdbcTemplate db, AccessControl access, PasswordEncoder encoder,
            InvitationMailer mailer, PlatformTransactionManager transactions,
            @Value("${gdas.public-base-url:http://localhost:8080}") String baseUrl) {
        this.db = db; this.access = access; this.encoder = encoder; this.mailer = mailer;
        this.transactions = new TransactionTemplate(transactions);
        URI uri = URI.create(baseUrl);
        boolean local = List.of("localhost", "127.0.0.1", "[::1]").contains(Objects.toString(uri.getHost(), ""));
        if (uri.getHost() == null || !("https".equals(uri.getScheme()) || (local && "http".equals(uri.getScheme())))
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !(uri.getPath().isEmpty() || uri.getPath().equals("/")))
            throw new IllegalArgumentException("GDAS_PUBLIC_BASE_URL must be an HTTPS origin (or local HTTP origin).");
        this.submissionLink = baseUrl.replaceAll("/+$", "") + "/#recommendation";
    }

    private void authorized(Map<String,Object> actor, long applicationId) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        access.application(applicationId, actor);
    }

    public Map<String,Object> issue(Map<String,Object> actor, long applicationId, Map<String,String> input) {
        Envelope envelope = transactions.execute(tx -> {
            authorized(actor, applicationId);
            lockApplication(applicationId);
            String email = required(input, "email", 200).toLowerCase(Locale.ROOT);
            if (!EmailAddressValidator.isValid(email)) throw bad("Provide a valid recommender email.");
            String recommenderName = optional(input, RECOMMENDER_NAME, 200);
            String instructions = required(input, "instructions", 2000);
            LocalDate deadline = deadline(required(input, "deadline", 10));
            if (db.queryForObject("SELECT COUNT(*) FROM invitations i WHERE i.application_id=? AND LOWER(i.email)=? "
                    + "AND (i.used=TRUE OR EXISTS (SELECT 1 FROM recommendation_invitation_details d WHERE d.invitation_id=i.id))",
                    Integer.class, applicationId, email) > 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This recommender already has an invitation. Use Resend if it is not submitted.");
            // Supersede unused legacy tokens for the same application and email as well.
            db.update("UPDATE invitations SET expires_at=CURRENT_TIMESTAMP WHERE application_id=? AND LOWER(email)=? AND used=FALSE", applicationId, email);
            String code = code(), login = "ref-" + UUID.randomUUID().toString().replace("-", "");
            String unavailableRecovery = encoder.encode(code());
            db.update("INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,question1,answer1,question2,answer2,role,approved) "
                + "VALUES(?,?,'Invited','Recommender',?,'Not supplied','Invitation account',?,'Contact the inviting advisor',?,'REFERENCE',TRUE)",
                login, encoder.encode(code), email, unavailableRecovery, unavailableRecovery);
            long accountId = db.queryForObject("SELECT id FROM accounts WHERE username=?", Long.class, login);
            Timestamp expires = expires(deadline);
            db.update("INSERT INTO invitations(application_id,email,token_hash,expires_at) VALUES(?,?,?,?)", applicationId, email, digest(code), expires);
            long invitationId = db.queryForObject("SELECT id FROM invitations WHERE token_hash=?", Long.class, digest(code));
            db.update("INSERT INTO recommendation_invitation_details(invitation_id,reference_account_id,created_by,instructions,deadline,"
                    + RECOMMENDER_NAME + ") VALUES(?,?,?,?,?,?)",
                invitationId, accountId, actor.get("id"), instructions, java.sql.Date.valueOf(deadline), recommenderName);
            return prepareDelivery(actor, applicationId, invitationId, email, login, code, instructions, deadline, expires, recommenderName);
        });
        return deliver(envelope);
    }

    public Map<String,Object> resend(Map<String,Object> actor, long applicationId, long invitationId, Map<String,String> input) {
        Envelope envelope = transactions.execute(tx -> {
            authorized(actor, applicationId);
            lockApplication(applicationId);
            var rows = db.queryForList("SELECT i.*,d.reference_account_id,d.instructions,d.deadline,d." + RECOMMENDER_NAME
                + ",a.username,a.approved,a.role "
                + "FROM invitations i JOIN recommendation_invitation_details d ON d.invitation_id=i.id "
                + "JOIN accounts a ON a.id=d.reference_account_id WHERE i.id=? AND i.application_id=? FOR UPDATE", invitationId, applicationId);
            if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            var invitation = rows.get(0);
            if (Boolean.TRUE.equals(invitation.get("used"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "A letter has already been submitted.");
            if (!Boolean.TRUE.equals(invitation.get("approved")) || !"REFERENCE".equals(invitation.get("role")))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The invitation account is disabled. Contact an administrator.");
            LocalDate deadline = deadline(input.containsKey("deadline") ? required(input, "deadline", 10) : invitation.get("deadline").toString());
            String instructions = input.containsKey("instructions") ? required(input, "instructions", 2000) : (String) invitation.get("instructions");
            String recommenderName = input.containsKey(RECOMMENDER_NAME)
                ? optional(input, RECOMMENDER_NAME, 200)
                : Objects.toString(invitation.get(RECOMMENDER_NAME), "");
            String code = code();
            Timestamp expires = expires(deadline);
            db.update("UPDATE invitations SET token_hash=?,expires_at=? WHERE id=?", digest(code), expires, invitationId);
            db.update("UPDATE accounts SET password_hash=?,failures=0,recovery_failures=0 WHERE id=?", encoder.encode(code), invitation.get("reference_account_id"));
            db.update("UPDATE recommendation_invitation_details SET deadline=?,instructions=?," + RECOMMENDER_NAME
                + "=? WHERE invitation_id=?",
                java.sql.Date.valueOf(deadline), instructions, recommenderName, invitationId);
            return prepareDelivery(actor, applicationId, invitationId, (String) invitation.get("email"), (String) invitation.get("username"), code, instructions, deadline, expires, recommenderName);
        });
        return deliver(envelope);
    }

    private void lockApplication(long applicationId) {
        String decision = db.queryForObject("SELECT decision FROM applications WHERE id=? FOR UPDATE", String.class, applicationId);
        if (!"UNDECIDED".equals(decision)) throw bad("Application has a final decision.");
    }

    private static String code() {
        byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static LocalDate deadline(String value) {
        LocalDate deadline = LocalDate.parse(value);
        if (deadline.isBefore(LocalDate.now(ZONE))) throw bad("The recommendation deadline must be today or later.");
        return deadline;
    }

    private static Timestamp expires(LocalDate deadline) {
        Instant expiry = Instant.now().plus(Duration.ofDays(7));
        Instant endOfDeadline = deadline.plusDays(1).atStartOfDay(ZONE).toInstant();
        return Timestamp.from(expiry.isBefore(endOfDeadline) ? expiry : endOfDeadline);
    }

    private Envelope prepareDelivery(Map<String,Object> actor, long applicationId, long invitationId, String email,
            String login, String code, String instructions, LocalDate deadline, Timestamp expires, String recommenderName) {
        var applicant = db.queryForMap("SELECT a.first_name,a.last_name,p.name AS program_name FROM applications x "
            + "JOIN accounts a ON a.id=x.account_id JOIN programs p ON p.id=x.program_id WHERE x.id=?", applicationId);
        db.update("INSERT INTO invitation_deliveries(invitation_id,requested_by,status) VALUES(?,?,'PENDING')", invitationId, actor.get("id"));
        long deliveryId = db.queryForObject("SELECT MAX(id) FROM invitation_deliveries WHERE invitation_id=?", Long.class, invitationId);
        String salutation = recommenderName.isBlank() ? "Dear recommender," : "Dear " + recommenderName + ",";
        String body = salutation + "\n\nPlease submit a recommendation for " + applicant.get("first_name") + " " + applicant.get("last_name")
            + " for " + applicant.get("program_name") + " (application #" + applicationId + ").\n\n"
            + "Request details:\n" + instructions + "\n\nSubmission link: " + submissionLink
            + "\nLogin name: " + login + "\nAuthorization code: " + code
            + "\nRecommendation deadline: " + deadline + " (end of day, America/Phoenix)"
            + "\nAuthorization code expires: " + expires.toInstant()
            + "\n\nUse the login name and authorization code on the submission page. This login only permits this recommendation."
            + " A resend invalidates all older codes. Contact the inviting advisor if the code expires.\n";
        return new Envelope(invitationId, deliveryId, email, "UA-GDAS recommendation request", body);
    }

    private Map<String,Object> deliver(Envelope envelope) {
        // Commit the code and PENDING attempt before contacting SMTP. Delivery failure never restores an old code.
        var result = mailer.send(envelope.recipient(), envelope.subject(), envelope.body());
        db.update("UPDATE invitation_deliveries SET status=?,error_code=?,completed_at=CURRENT_TIMESTAMP WHERE id=?",
            result.status(), result.errorCode(), envelope.deliveryId());
        var response = new LinkedHashMap<String,Object>();
        response.put("invitation_id", envelope.invitationId());
        response.put("delivery_id", envelope.deliveryId());
        response.put("delivery_status", result.status());
        if (result.errorCode() != null) response.put("error_code", result.errorCode());
        if ("PREVIEW".equals(result.status())) response.put("email_preview", Map.of("to", envelope.recipient(), "subject", envelope.subject(), "body", envelope.body()));
        return response;
    }

    public List<Map<String,Object>> list(Map<String,Object> actor, long applicationId) {
        authorized(actor, applicationId);
        var rows = db.queryForList("SELECT i.id,i.email,i.expires_at,i.used,a.username AS login_name,d.instructions,d.deadline,"
            + "d.created_at,d." + RECOMMENDER_NAME + ",l.created_at AS completed_at "
            + "FROM invitations i JOIN recommendation_invitation_details d ON d.invitation_id=i.id "
            + "JOIN accounts a ON a.id=d.reference_account_id "
            + "LEFT JOIN recommendation_letters l ON l.invitation_id=i.id "
            + "WHERE i.application_id=? ORDER BY i.id", applicationId);
        for (var row : rows) {
            row.put("state", Boolean.TRUE.equals(row.get("used")) ? "SUBMITTED" : ((Timestamp) row.get("expires_at")).toInstant().isAfter(Instant.now()) ? "ACTIVE" : "EXPIRED");
            row.put("deliveries", db.queryForList("SELECT id,status,error_code,created_at,completed_at FROM invitation_deliveries WHERE invitation_id=? ORDER BY id DESC", row.get("id")));
        }

        return rows;
    }

    private static String optional(Map<String, String> input, String key, int maxLength) {
        String value = Objects.toString(input.get(key), "").trim();
        if (value.length() > maxLength) {
            throw bad("The " + key.replace('_', ' ') + " must be " + maxLength + " characters or fewer.");
        }
        return value;
    }

    public Map<String,Object> ownInvitation(Map<String,Object> actor) {
        access.requireRole(actor, "REFERENCE");
        if (!actor.containsKey("invitation_id")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return db.queryForMap("SELECT i.expires_at,d.deadline,d.instructions,a.first_name,a.last_name,p.name AS program_name "
            + "FROM recommendation_invitation_details d JOIN invitations i ON i.id=d.invitation_id JOIN applications x ON x.id=i.application_id "
            + "JOIN accounts a ON a.id=x.account_id JOIN programs p ON p.id=x.program_id WHERE d.reference_account_id=?", actor.get("id"));
    }
}

