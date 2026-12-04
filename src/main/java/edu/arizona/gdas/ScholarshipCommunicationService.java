package edu.arizona.gdas;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.bad;

/** Durable outbox and recipient management for current and prospective scholarship sponsor/donor communications (8.4.2). */
@Service
public class ScholarshipCommunicationService {
    public record Queued(long id) {}
    public static final Set<String> KINDS = Set.of("CYCLE_DATES", "APPLICANT_NOTIFICATION", "AWARD_REPORT");
    public static final Set<String> AUDIENCES = Set.of("CURRENT", "PROSPECTIVE", "BOTH");

    private record Recipient(Long accountId, String email, String audience) {}

    private final JdbcTemplate db;
    private final AccessControl access;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;
    private final String base;

    public ScholarshipCommunicationService(
        JdbcTemplate db,
        AccessControl access,
        ObjectMapper json,
        ApplicationEventPublisher events,
        @Value("${gdas.public-base-url}") String base
    ) {
        this.db = db;
        this.access = access;
        this.json = json;
        this.events = events;
        this.base = base;
    }

    public List<Map<String, Object>> listProspectiveSponsors(Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        return db.queryForList("SELECT * FROM prospective_sponsors ORDER BY LOWER(name), id");
    }

    @Transactional
    public Map<String, Object> addProspectiveSponsor(Map<String, Object> actor, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        if (!Set.of("name", "email", "organization", "notes").containsAll(input.keySet())) {
            throw bad("Unknown prospective sponsor field.");
        }
        String name = AdmissionsService.required(input, "name", 200);
        String email = AdmissionsService.required(input, "email", 200).toLowerCase(Locale.ROOT);
        if (!EmailAddressValidator.isValid(email)) throw bad("Provide a valid email address.");
        String organization = Objects.toString(input.get("organization"), "").trim();
        if (organization.length() > 200) throw bad("Organization exceeds 200 characters.");
        String notes = Objects.toString(input.get("notes"), "").trim();
        if (notes.length() > 2000) throw bad("Notes exceed 2000 characters.");
        var existing = db.queryForList("SELECT id FROM prospective_sponsors WHERE LOWER(email)=LOWER(?)", Long.class, email);
        if (!existing.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "A prospective sponsor with that email already exists.");

        var key = new GeneratedKeyHolder();
        long actorId = ((Number) actor.get("id")).longValue();
        db.update(c -> {
            var ps = c.prepareStatement(
                "INSERT INTO prospective_sponsors(name,email,organization,notes,created_by) VALUES(?,?,?,?,?)",
                new String[]{"id"}
            );
            ps.setString(1, name);
            ps.setString(2, email);
            ps.setString(3, organization);
            ps.setString(4, notes);
            ps.setLong(5, actorId);
            return ps;
        }, key);
        return db.queryForMap("SELECT * FROM prospective_sponsors WHERE id=?", Objects.requireNonNull(key.getKey()).longValue());
    }

    @Transactional
    public void deleteProspectiveSponsor(Map<String, Object> actor, long id) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        if (db.update("DELETE FROM prospective_sponsors WHERE id=?", id) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @Transactional
    public Map<String, Object> sendCycleDates(Map<String, Object> actor, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        if (!Set.of("award_year", "application_open_date", "application_deadline", "award_notification_date", "audience", "additional_recipients", "message").containsAll(input.keySet())) {
            throw bad("Unknown cycle communication field.");
        }
        int awardYear = parseYear(input.get("award_year"));
        LocalDate openDate = LocalDate.parse(AdmissionsService.required(input, "application_open_date", 10));
        LocalDate deadline = LocalDate.parse(AdmissionsService.required(input, "application_deadline", 10));
        if (deadline.isBefore(openDate)) throw bad("Application deadline cannot precede opening date.");
        String rawNotify = Objects.toString(input.get("award_notification_date"), "").trim();
        LocalDate notifyDate = rawNotify.isEmpty() ? null : LocalDate.parse(rawNotify);
        if (notifyDate != null && notifyDate.isBefore(deadline)) {
            throw bad("Award notification date cannot precede application deadline.");
        }
        String audience = Objects.toString(input.get("audience"), "BOTH").trim();
        if (!AUDIENCES.contains(audience)) throw bad("Choose CURRENT, PROSPECTIVE, or BOTH.");
        String notes = Objects.toString(input.get("message"), "").trim();
        if (notes.length() > 4000) throw bad("Message exceeds 4000 characters.");

        var recipients = new LinkedHashMap<String, Recipient>();
        if ("CURRENT".equals(audience) || "BOTH".equals(audience)) {
            for (var row : db.queryForList("SELECT id,email FROM accounts WHERE approved=TRUE AND role IN ('SPONSOR','DONOR') ORDER BY id")) {
                addRecipient(recipients, ((Number) row.get("id")).longValue(), Objects.toString(row.get("email"), ""), "CURRENT", true);
            }
        }
        if ("PROSPECTIVE".equals(audience) || "BOTH".equals(audience)) {
            for (var row : db.queryForList("SELECT email FROM prospective_sponsors ORDER BY id")) {
                addRecipient(recipients, null, Objects.toString(row.get("email"), ""), "PROSPECTIVE", true);
            }
        }
        for (String extra : parseEmailList(input.get("additional_recipients"))) {
            addRecipient(recipients, null, extra, "PROSPECTIVE", true);
        }
        if (recipients.isEmpty()) throw bad("No current or prospective sponsor recipients found for the selected audience.");

        int openScholarships = db.queryForObject(
            "SELECT COUNT(*) FROM scholarships WHERE award_year=? AND status='OPEN'",
            Integer.class,
            awardYear
        );
        String subject = "Engineering Scholarships " + awardYear + " — Key Dates & Application Deadlines";
        var body = new StringBuilder();
        body.append("College of Engineering Scholarship Cycle — ").append(awardYear).append("\n\n");
        body.append("Key Dates and Deadlines:\n");
        body.append("- Applications Open: ").append(openDate).append("\n");
        body.append("- Application Deadline: ").append(deadline).append("\n");
        if (notifyDate != null) body.append("- Planned Award Notification Date: ").append(notifyDate).append("\n");
        body.append("- Active ").append(awardYear).append(" Scholarships Currently Open: ").append(openScholarships).append("\n");
        if (!notes.isEmpty()) body.append("\nAdditional Information:\n").append(notes).append("\n");
        body.append("\nManage or sponsor scholarships at: ").append(base).append("/#scholarships\n");

        long actorId = ((Number) actor.get("id")).longValue();
        List<Long> ids = queueAll(null, actorId, "CYCLE_DATES", awardYear, subject, body.toString(), recipients.values());
        return Map.of("queued", ids.size(), "communication_ids", ids);
    }

    @Transactional
    public Map<String, Object> sendScholarshipNotification(Map<String, Object> actor, long scholarshipId, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        if (!Set.of("kind", "additional_recipients", "note").containsAll(input.keySet())) {
            throw bad("Unknown sponsor notification field.");
        }
        String kind = AdmissionsService.required(input, "kind", 40);
        if (!Set.of("APPLICANT_NOTIFICATION", "AWARD_REPORT").contains(kind)) {
            throw bad("Choose APPLICANT_NOTIFICATION or AWARD_REPORT.");
        }
        String note = Objects.toString(input.get("note"), "").trim();
        if (note.length() > 4000) throw bad("Note exceeds 4000 characters.");

        var scholarship = loadScholarship(scholarshipId);
        var recipients = resolveScholarshipSponsors(scholarship, parseEmailList(input.get("additional_recipients")));
        if (recipients.isEmpty()) {
            throw bad("Provide a sponsor email address or assign a valid contact email on the scholarship.");
        }

        long actorId = ((Number) actor.get("id")).longValue();
        int awardYear = ((Number) scholarship.get("award_year")).intValue();
        String subject;
        String body;
        if ("APPLICANT_NOTIFICATION".equals(kind)) {
            subject = "Applicant Update: " + scholarship.get("name") + " (" + awardYear + ")";
            body = buildApplicantNotificationBody(scholarship, note);
        } else {
            int awardedCount = ((Number) scholarship.get("awarded_count")).intValue();
            if (awardedCount <= 0) throw bad("Record at least one scholarship award before sending an award report.");
            subject = "Post-Award Report: " + scholarship.get("name") + " (" + awardYear + ")";
            body = buildAwardReportBody(scholarship, note);
        }
        List<Long> ids = queueAll(scholarshipId, actorId, kind, awardYear, subject, body, recipients);
        return Map.of("queued", ids.size(), "communication_ids", ids);
    }

    @Transactional
    public void notifySponsorsOnSubmission(long scholarshipId, Map<String, Object> applicantActor) {
        var scholarship = loadScholarship(scholarshipId);
        var recipients = resolveScholarshipSponsors(scholarship, List.of());
        if (recipients.isEmpty()) return;
        long actorId = ((Number) applicantActor.get("id")).longValue();
        int awardYear = ((Number) scholarship.get("award_year")).intValue();
        String subject = "New Scholarship Applicant: " + scholarship.get("name") + " (" + awardYear + ")";
        String body = buildApplicantNotificationBody(scholarship, "An applicant submitted an online application.");
        queueAll(scholarshipId, actorId, "APPLICANT_NOTIFICATION", awardYear, subject, body, recipients);
    }

    public List<Map<String, Object>> listCommunications(Map<String, Object> actor, Map<String, String> filters) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "SPONSOR", "DONOR");
        if (!Set.of("scholarship_id", "kind", "award_year").containsAll(filters.keySet())) {
            throw bad("Unknown communication filter.");
        }
        boolean isStaff = List.of("ADMIN", "ADVISOR").contains(actor.get("role"));
        var sql = new StringBuilder(
            "SELECT c.*,s.name AS scholarship_name FROM scholarship_sponsor_communications c "
                + "LEFT JOIN scholarships s ON s.id=c.scholarship_id WHERE 1=1"
        );
        var args = new ArrayList<Object>();
        if (!isStaff) {
            sql.append(" AND (c.recipient_account_id=? OR LOWER(c.recipient_email)=LOWER(?))");
            args.add(actor.get("id"));
            args.add(Objects.toString(actor.get("email"), ""));
        }
        if (!filters.getOrDefault("scholarship_id", "").isBlank()) {
            sql.append(" AND c.scholarship_id=?");
            args.add(Long.parseLong(filters.get("scholarship_id").trim()));
        }
        if (!filters.getOrDefault("kind", "").isBlank()) {
            String kind = filters.get("kind").trim();
            if (!KINDS.contains(kind)) throw bad("Invalid communication kind.");
            sql.append(" AND c.kind=?");
            args.add(kind);
        }
        if (!filters.getOrDefault("award_year", "").isBlank()) {
            sql.append(" AND c.award_year=?");
            args.add(parseYear(filters.get("award_year")));
        }
        sql.append(" ORDER BY c.id DESC");
        return db.queryForList(sql.toString(), args.toArray());
    }

    @Transactional
    public void retry(Map<String, Object> actor, long communicationId) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        var rows = db.queryForList("SELECT status FROM scholarship_sponsor_communications WHERE id=? FOR UPDATE", communicationId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if ("SMTP_ACCEPTED".equals(rows.get(0).get("status"))) {
            throw bad("The mail server already accepted this communication.");
        }
        db.update("UPDATE scholarship_sponsor_communications SET status='PENDING' WHERE id=?", communicationId);
        events.publishEvent(new Queued(communicationId));
    }

    private Map<String, Object> loadScholarship(long scholarshipId) {
        var rows = db.queryForList("SELECT * FROM scholarships WHERE id=?", scholarshipId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    private Collection<Recipient> resolveScholarshipSponsors(Map<String, Object> scholarship, List<String> additionalEmails) {
        var recipients = new LinkedHashMap<String, Recipient>();
        var creators = db.queryForList("SELECT id,role,email FROM accounts WHERE id=?", scholarship.get("created_by"));
        if (!creators.isEmpty()) {
            var creator = creators.get(0);
            if (List.of("SPONSOR", "DONOR").contains(creator.get("role"))) {
                addRecipient(recipients, ((Number) creator.get("id")).longValue(), Objects.toString(creator.get("email"), ""), "CURRENT", false);
            }
        }
        String contactInfo = Objects.toString(scholarship.get("contact_info"), "").trim();
        if (EmailAddressValidator.isValid(contactInfo)) {
            addRecipient(recipients, null, contactInfo, "CURRENT", false);
        }
        for (String extra : additionalEmails) {
            addRecipient(recipients, null, extra, "CURRENT", true);
        }
        return recipients.values();
    }

    private String buildApplicantNotificationBody(Map<String, Object> scholarship, String note) {
        long scholarshipId = ((Number) scholarship.get("id")).longValue();
        var submitted = db.queryForList(
            "SELECT sa.status,sa.submitted_at,sa.details,u.first_name,u.last_name FROM scholarship_applications sa "
                + "JOIN accounts u ON u.id=sa.account_id "
                + "WHERE sa.scholarship_id=? AND sa.status IN ('SUBMITTED','AWARDED','NOT_SELECTED') ORDER BY sa.submitted_at DESC, sa.id DESC",
            scholarshipId
        );
        int max = ((Number) scholarship.get("max_awards")).intValue();
        int awarded = ((Number) scholarship.get("awarded_count")).intValue();
        var body = new StringBuilder();
        body.append("Scholarship Applicant Notification\n");
        body.append("Scholarship: ").append(scholarship.get("name")).append(" (").append(scholarship.get("college")).append(")\n");
        body.append("Award Year: ").append(scholarship.get("award_year")).append("\n");
        body.append("Application Deadline: ").append(scholarship.get("deadline")).append("\n");
        body.append("Awards Remaining: ").append(Math.max(0, max - awarded)).append(" of ").append(max).append("\n");
        body.append("Submitted Applicants: ").append(submitted.size()).append("\n\n");
        for (var row : submitted) {
            var d = decode(row.get("details"));
            String name = Objects.toString(d.get("full_name"), row.get("first_name") + " " + row.get("last_name"));
            body.append("- ").append(name)
                .append(" | Major: ").append(Objects.toString(d.get("major"), "Not listed"))
                .append(" | GPA: ").append(Objects.toString(d.get("gpa"), "N/A"))
                .append(" | Status: ").append(row.get("status")).append("\n");
        }
        if (!note.isEmpty()) body.append("\nNote:\n").append(note).append("\n");
        body.append("\nView scholarship details at: ").append(base).append("/#scholarships\n");
        return body.toString();
    }

    private String buildAwardReportBody(Map<String, Object> scholarship, String note) {
        long scholarshipId = ((Number) scholarship.get("id")).longValue();
        var apps = db.queryForList(
            "SELECT sa.status,sa.details,u.first_name,u.last_name FROM scholarship_applications sa "
                + "JOIN accounts u ON u.id=sa.account_id "
                + "WHERE sa.scholarship_id=? AND sa.status IN ('SUBMITTED','AWARDED','NOT_SELECTED') ORDER BY sa.id",
            scholarshipId
        );
        var awardedRows = apps.stream().filter(r -> "AWARDED".equals(r.get("status"))).toList();
        long notSelected = apps.stream().filter(r -> "NOT_SELECTED".equals(r.get("status"))).count();
        BigDecimal perAward = (BigDecimal) scholarship.get("amount");
        int awardedCount = ((Number) scholarship.get("awarded_count")).intValue();
        int maxAwards = ((Number) scholarship.get("max_awards")).intValue();
        BigDecimal totalDisbursed = perAward.multiply(BigDecimal.valueOf(awardedCount));

        var body = new StringBuilder();
        body.append("Post-Award Scholarship Report\n");
        body.append("Scholarship: ").append(scholarship.get("name")).append(" (").append(scholarship.get("college")).append(")\n");
        body.append("Award Year: ").append(scholarship.get("award_year")).append("\n");
        body.append("Frequency: ").append(scholarship.get("frequency")).append("\n");
        body.append("Amount Per Award: USD ").append(perAward).append("\n");
        body.append("Awards Granted: ").append(awardedCount).append(" of ").append(maxAwards).append("\n");
        body.append("Total Awarded Amount: USD ").append(totalDisbursed).append("\n");
        body.append("Total Submitted Applicants: ").append(apps.size()).append(" (Not Selected: ").append(notSelected).append(")\n");
        body.append("Selection Requirements: ").append(scholarship.get("selection_requirements")).append("\n");
        body.append("Disbursement Requirements: ").append(scholarship.get("disbursement_requirements")).append("\n\n");
        body.append("Awarded Recipients:\n");
        for (var row : awardedRows) {
            var d = decode(row.get("details"));
            String name = Objects.toString(d.get("full_name"), row.get("first_name") + " " + row.get("last_name"));
            body.append("- ").append(name)
                .append(" | Major: ").append(Objects.toString(d.get("major"), "Not listed"))
                .append(" | GPA: ").append(Objects.toString(d.get("gpa"), "N/A")).append("\n");
        }
        if (!note.isEmpty()) body.append("\nAdditional Report Notes:\n").append(note).append("\n");
        body.append("\nPortal: ").append(base).append("/#scholarships\n");
        return body.toString();
    }

    private List<Long> queueAll(
        Long scholarshipId,
        long requestedBy,
        String kind,
        Integer awardYear,
        String subject,
        String body,
        Collection<Recipient> recipients
    ) {
        var ids = new ArrayList<Long>();
        for (var recipient : recipients) {
            var key = new GeneratedKeyHolder();
            db.update(c -> {
                var ps = c.prepareStatement(
                    "INSERT INTO scholarship_sponsor_communications(scholarship_id,recipient_account_id,recipient_email,audience,kind,award_year,subject,body,requested_by) VALUES(?,?,?,?,?,?,?,?,?)",
                    new String[]{"id"}
                );
                if (scholarshipId == null) ps.setNull(1, java.sql.Types.BIGINT);
                else ps.setLong(1, scholarshipId);
                if (recipient.accountId() == null) ps.setNull(2, java.sql.Types.BIGINT);
                else ps.setLong(2, recipient.accountId());
                ps.setString(3, recipient.email());
                ps.setString(4, recipient.audience());
                ps.setString(5, kind);
                if (awardYear == null) ps.setNull(6, java.sql.Types.INTEGER);
                else ps.setInt(6, awardYear);
                ps.setString(7, subject);
                ps.setString(8, body);
                ps.setLong(9, requestedBy);
                return ps;
            }, key);
            long id = Objects.requireNonNull(key.getKey()).longValue();
            ids.add(id);
            events.publishEvent(new Queued(id));
        }
        return ids;
    }

    private void addRecipient(Map<String, Recipient> map, Long accountId, String rawEmail, String audience, boolean strict) {
        String email = Objects.toString(rawEmail, "").trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty()) return;
        if (!EmailAddressValidator.isValid(email)) {
            if (strict) throw bad("Invalid recipient email address: " + rawEmail);
            return;
        }
        map.putIfAbsent(email, new Recipient(accountId, email, audience));
    }

    private static List<String> parseEmailList(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split("[,;\\r?\\n]+")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static int parseYear(String raw) {
        if (raw == null || raw.isBlank()) throw bad("Provide a valid award_year.");
        try {
            int y = Integer.parseInt(raw.trim());
            if (y < 2000 || y > 2100) throw new NumberFormatException();
            return y;
        } catch (NumberFormatException e) {
            throw bad("award_year must be an integer between 2000 and 2100.");
        }
    }

    private Map<String, Object> decode(Object raw) {
        try {
            return json.readValue(Objects.toString(raw, "{}"), new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }
}
