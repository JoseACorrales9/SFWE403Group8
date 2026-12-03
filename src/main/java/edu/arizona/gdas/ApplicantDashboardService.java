package edu.arizona.gdas;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.*;

@Service
public class ApplicantDashboardService {
    private final JdbcTemplate db;
    private final AccessControl access;
    private final NotificationService mail;

    public ApplicantDashboardService(JdbcTemplate db, AccessControl access, NotificationService mail) {
        this.db = db;
        this.access = access;
        this.mail = mail;
    }

    // Explicit applicant-facing fields: do not join internal reviews or
    // recommendation letters.
    private static final String SUMMARY = "SELECT a.id,a.program_id,a.status,a.decision,a.updated_at,"
            + "p.name AS program_name,a.term,a.campus,a.intent,a.accepted_at,p.deadline AS program_deadline "
            + "FROM applications a JOIN programs p ON p.id=a.program_id ";

    public List<Map<String, Object>> dashboard(Map<String, Object> actor) {
        access.requireRole(actor, "STUDENT", "APPLICANT");
        return db.queryForList(SUMMARY + "WHERE a.account_id=? ORDER BY a.updated_at DESC,a.id DESC", actor.get("id"))
                .stream().map(this::decorate).toList();
    }

    public Map<String, Object> summary(Map<String, Object> actor, long applicationId) {
        access.application(applicationId, actor);
        return decorate(db.queryForMap(SUMMARY + "WHERE a.id=?", applicationId));
    }

    private Map<String, Object> decorate(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();

        for (var entry : row.entrySet()) {
            result.put(
                    entry.getKey().toLowerCase(java.util.Locale.ROOT),
                    entry.getValue());
        }

        result.put("status_label",
                Boolean.TRUE.equals(result.get("intent"))
                        ? "Intent to Matriculate"
                        : ApplicationTerminology.stateLabel((String) result.get("status")));

        result.put("decision_label",
                ApplicationTerminology.decisionLabel((String) result.get("decision")));

        result.put("deadline_state",
                deadlineState((Date) result.get("program_deadline")));

        long id = ((Number) result.get("id")).longValue();

        var requests = requestRows(id);

        result.put("requests", requests);
        result.put("outstanding_count",
                requests.stream().filter(r -> "OPEN".equals(r.get("status"))).count());

        result.put("messages", messageRows(id));

        return result;
    }

    static String deadlineState(Date date) {
        if (date == null)
            return "NONE";
        LocalDate today = LocalDate.now(ZoneId.of("America/Phoenix"));
        if (date.toLocalDate().isBefore(today))
            return "OVERDUE";
        return date.toLocalDate().equals(today) ? "TODAY" : "UPCOMING";
    }

    public List<Map<String, Object>> messages(Map<String, Object> actor, long applicationId) {
        access.application(applicationId, actor);
        return messageRows(applicationId);
    }

    private List<Map<String, Object>> messageRows(long applicationId) {
        // This table contains only applicant-facing correspondence and system status
        // messages.
        return db.queryForList(
                "SELECT id,application_id,body,created_at FROM messages WHERE application_id=? ORDER BY created_at,id",
                applicationId);
    }

    public List<Map<String, Object>> requests(Map<String, Object> actor, long applicationId) {
        access.application(applicationId, actor);
        return requestRows(applicationId);
    }

    private List<Map<String, Object>> requestRows(long applicationId) {
        var rows = db.queryForList("SELECT id,application_id,body,due_date,status,created_at,resolved_at "
                + "FROM application_requests WHERE application_id=? "
                + "ORDER BY CASE WHEN status='OPEN' THEN 0 ELSE 1 END,due_date NULLS LAST,id", applicationId);
        for (var row : rows)
            row.put("deadline_state", "RESOLVED".equals(row.get("status"))
                    ? "RESOLVED"
                    : deadlineState((Date) row.get("due_date")));
        return rows;
    }

    @Transactional
    public void requestInformation(Map<String, Object> actor, long applicationId, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        access.application(applicationId, actor);
        if (!Set.of("body", "due_date").containsAll(input.keySet()))
            throw bad("Only request text and a deadline can be supplied.");
        String body = required(input, "body", 2000);
        String date = Objects.toString(input.get("due_date"), "").trim();
        Date deadline = date.isEmpty() ? null : Date.valueOf(LocalDate.parse(date));
        db.update("INSERT INTO application_requests(application_id,body,due_date,created_by) VALUES(?,?,?,?)",
                applicationId, body, deadline, actor.get("id"));
        mail.applicant(applicationId, actor, "INFORMATION_REQUEST", "Additional application information requested",
                body + "\nDue: " + (deadline == null ? "No deadline" : deadline));
    }

    @Transactional
    public void resolveRequest(Map<String, Object> actor, long applicationId, long requestId) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        access.application(applicationId, actor);
        var rows = db.queryForList("SELECT status FROM application_requests WHERE id=? AND application_id=? FOR UPDATE",
                requestId, applicationId);
        if (rows.isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if ("RESOLVED".equals(rows.get(0).get("status")))
            return;
        db.update(
                "UPDATE application_requests SET status='RESOLVED',resolved_at=CURRENT_TIMESTAMP,resolved_by=? WHERE id=? AND application_id=?",
                actor.get("id"), requestId, applicationId);
    }
}
