package edu.arizona.gdas;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static edu.arizona.gdas.AdmissionsService.*;

@Service
public class WorkflowService {
    private static final String STATUS = "status";
    private static final String DECISION = "decision";
    private static final String PROGRAM_ID = "program_id";
    private static final String APPLICATION_COUNT = "application_count";
    private final JdbcTemplate db;
    private final AccessControl access;
    private final ApplicationSearchService applicationSearch;
    private final NotificationService mail;
    private final LifecycleService lifecycle;

    public WorkflowService(JdbcTemplate db, AccessControl access, ApplicationSearchService applicationSearch,
            NotificationService mail, LifecycleService lifecycle) {
        this.db = db;
        this.access = access;
        this.applicationSearch = applicationSearch;
        this.mail = mail;
        this.lifecycle = lifecycle;
    }

    @Transactional
    public void profile(Map<String, Object> actor, Map<String, String> input) {
        access.requireRole(actor, "STUDENT", "APPLICANT");
        if (!Set.of("first_name", "last_name", "email", "phone", "net_id").containsAll(input.keySet()))
            throw bad("Only your contact information can be changed here.");
        String email = required(input, "email", 200);
        if (!EmailAddressValidator.isValid(email))
            throw bad("Provide a valid email.");
        String netId = Objects.toString(input.get("net_id"), "").trim();
        if (netId.length() > 80)
            throw bad("NetID is too long.");
        db.update("UPDATE accounts SET first_name=?,last_name=?,email=?,phone=?,net_id=? WHERE id=?",
                required(input, "first_name", 100), required(input, "last_name", 100), email,
                required(input, "phone", 40), netId, actor.get("id"));
    }

    public List<Map<String, Object>> reviews(Map<String, Object> actor, long id) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER");
        access.application(id, actor);
        if ("REVIEWER".equals(actor.get("role")))
            return db.queryForList("SELECT * FROM application_reviews WHERE application_id=? AND reviewer_id=?", id,
                    actor.get("id"));
        var result = db.queryForList(
                "SELECT ar.account_id AS reviewer_id,a.username,r.comments,r.recommendation,COALESCE(r.review_status,'NOT_STARTED') AS review_status,r.updated_at,ar.due_date,ar.last_notified_at FROM application_reviewers ar JOIN accounts a ON a.id=ar.account_id LEFT JOIN application_reviews r ON r.application_id=ar.application_id AND r.reviewer_id=ar.account_id WHERE ar.application_id=? ORDER BY ar.account_id",
                id);
        result.addAll(db.queryForList(
                "SELECT r.reviewer_id,a.username,r.comments,r.recommendation,r.review_status,r.updated_at FROM application_reviews r JOIN accounts a ON a.id=r.reviewer_id WHERE r.application_id=? AND NOT EXISTS(SELECT 1 FROM application_reviewers ar WHERE ar.application_id=r.application_id AND ar.account_id=r.reviewer_id)",
                id));
        return result;
    }

    private void undecided(long id) {
        String decision = db.queryForObject("SELECT decision FROM applications WHERE id=? FOR UPDATE", String.class,
                id);
        if (!"UNDECIDED".equals(decision))
            throw bad("Application has a final decision.");
    }

    @Transactional
    public void review(Map<String, Object> actor, long id, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER");
        access.application(id, actor);
        undecided(id);
        if (!Set.of("comments", "recommendation", "review_status").containsAll(input.keySet()))
            throw bad("Only review fields can be changed here.");
        String comments = required(input, "comments", 4000), recommendation = required(input, "recommendation", 20),
                status = required(input, "review_status", 20);
        if (!List.of("RECOMMEND", "DO_NOT_RECOMMEND", "DEFER").contains(recommendation)
                || !List.of("IN_PROGRESS", "COMPLETED").contains(status))
            throw bad("Invalid review recommendation or status.");
        db.update(
                "MERGE INTO application_reviews(application_id,reviewer_id,comments,recommendation,review_status,updated_at) KEY(application_id,reviewer_id) VALUES(?,?,?,?,?,CURRENT_TIMESTAMP)",
                id, actor.get("id"), comments, recommendation, status);
    }

    @Transactional
    public void communicate(Map<String, Object> actor, long id, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        access.application(id, actor);
        String body = required(input, "body", 2000);
        db.update("INSERT INTO messages(application_id,body) VALUES(?,?)", id, body);
        mail.applicant(id, actor, "APPLICANT_MESSAGE", "Graduate application correspondence", body);

    }

    @Transactional
    public void status(Map<String, Object> actor, long id, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        access.application(id, actor);
        undecided(id);
        String status = required(input, STATUS, 30);
        if (!ApplicationTerminology.STATES.containsKey(status))
            throw bad("Invalid application status.");
        db.update("UPDATE applications SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", status, id);
        db.update("INSERT INTO messages(application_id,body) VALUES(?,?)", id, "Application status updated to "
                + ApplicationTerminology.stateLabel(status) + " by " + actor.get("username") + ".");
    }

    @Transactional
    public void decision(Map<String, Object> actor, long id, Map<String, String> input) {
        access.requireRole(actor, "ADMIN");
        access.application(id, actor);
        undecided(id);
        String decision = required(input, DECISION, 30);
        if (!ApplicationTerminology.DECISIONS.containsKey(decision) || "UNDECIDED".equals(decision))
            throw bad("Invalid final admission decision.");
        var application = db.queryForMap("SELECT status,department_decision FROM applications WHERE id=?", id);
        if ("IN_PROCESS".equals(application.get("status")))
            throw bad("Submit the application before recording a final decision.");
        if ("UNDECIDED".equals(application.get("department_decision")))
            throw bad("Record the department recommendation before the College decision.");
        db.update("UPDATE applications SET decision=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", decision, id);
        lifecycle.formalDecision(id, actor, decision);
        db.update("INSERT INTO messages(application_id,body) VALUES(?,?)", id, "Final admission decision: "
                + ApplicationTerminology.decisionLabel(decision) + ". Recorded by " + actor.get("username") + ".");
    }

    public List<Map<String, Object>> reports(Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> application : applicationSearch.search(actor, Map.of())) {
            String key = application.get(PROGRAM_ID) + "|" + application.get(STATUS) + "|" + application.get(DECISION);
            Map<String, Object> row = grouped.computeIfAbsent(key, ignored -> {
                Map<String, Object> value = new LinkedHashMap<>();
                value.put(PROGRAM_ID, application.get(PROGRAM_ID));
                value.put("name", application.get("program_name"));
                value.put(STATUS, application.get(STATUS));
                value.put(DECISION, application.get(DECISION));
                value.put(APPLICATION_COUNT, 0L);
                return value;
            });
            row.put(APPLICATION_COUNT, ((Number) row.get(APPLICATION_COUNT)).longValue() + 1L);
        }
        return new ArrayList<>(grouped.values());
    }

    public List<Map<String, Object>> applicationReport(Map<String, Object> actor, Map<String, String> filters) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        String type = filters.getOrDefault("report_type", "STATUS");
        if (!Set.of("CURRENT", "STATUS", "TAILORED", "ACCEPTED", "DENIED_DEFERRED", "PENDING").contains(type))
            throw bad("Invalid report type.");
        var searchFilters = new java.util.HashMap<>(filters);
        searchFilters.remove("limit");
        searchFilters.remove("offset");
        var rows = applicationSearch.search(actor, searchFilters);
        if (type.equals("CURRENT"))
            rows.removeIf(r -> "IN_PROCESS".equals(r.get("status")));
        if (type.equals("ACCEPTED"))
            rows.removeIf(r -> !"ADMIT".equals(r.get("decision")));
        if (type.equals("DENIED_DEFERRED"))
            rows.removeIf(r -> !Set.of("DENY", "DEFER").contains(r.get("decision")));
        if (type.equals("PENDING"))
            rows.removeIf(r -> !"UNDECIDED".equals(r.get("decision"))
                    || !Set.of("SUBMITTED", "IN_REVIEW").contains(r.get("status")));
        rows = applicationSearch.paginate(rows, filters);
        var columns = reportColumns(filters);
        return rows.stream().map(r -> {
            Map<String, Object> projected = new LinkedHashMap<>();
            for (String c : columns)
                projected.put(c, applicationSearch.field(r, c));
            return projected;
        }).toList();
    }

    public List<String> reportColumns(Map<String, String> filters) {
        if (!filters.getOrDefault("columns", "").isBlank()) {
            var selected = Arrays.stream(filters.get("columns").split(",")).map(String::trim).toList();
            if (selected.size() > 80)
                throw bad("Select at most 80 columns.");
            selected.forEach(applicationSearch::validateField);
            return selected;
        }
        return ApplicationSearchService.REPORT_FIELDS;
    }

    public String applicationReportCsv(Map<String, Object> actor, Map<String, String> filters) {
        var rows = applicationReport(actor, filters);
        var columns = reportColumns(filters);
        var csv = new StringBuilder(String.join(",", columns)).append("\r\n");
        for (var row : rows) {
            for (int i = 0; i < columns.size(); i++) {
                if (i > 0)
                    csv.append(',');
                csv.append(csvCell(applicationSearch.csvValue(row.get(columns.get(i)))));
            }
            csv.append("\r\n");
        }
        return csv.toString();
    }

    private static String csvCell(Object value) {
        String text = Objects.toString(value, "");
        if (text.stripLeading().matches("(?s)^[=+@-].*"))
            text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
