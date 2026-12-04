package edu.arizona.gdas;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.*;

@Service
public class LifecycleService {
    private final JdbcTemplate db;
    private final AccessControl access;
    private final NotificationService mail;
    private final ObjectMapper json;
    private final ApplicationValidationService validation;
    private final String base;

    public LifecycleService(JdbcTemplate db, AccessControl access, NotificationService mail, ObjectMapper json,
            ApplicationValidationService validation, @Value("${gdas.public-base-url}") String base) {
        this.db = db;
        this.access = access;
        this.mail = mail;
        this.json = json;
        this.validation = validation;
        this.base = base;
    }

    Map<String, Object> fields(Object value) {
        try {
            return json.readValue(value.toString(), new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception e) {
            throw new IllegalStateException("Invalid stored JSON", e);
        }
    }

    String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    Map<String, Object> staff(long id, Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        return access.application(id, actor);
    }

    Map<String, Object> lock(long id) {
        return db.queryForMap("SELECT * FROM applications WHERE id=? FOR UPDATE", id);
    }

    void undecided(Map<String, Object> a) {
        if (!"UNDECIDED".equals(a.get("decision")))
            throw bad("Application has a final decision.");
    }

    String link(long id) {
        return base + "/#application-" + id;
    }

    @Transactional
    public Map<String, Object> payment(long id, Map<String, Object> actor, Map<String, String> input) {
        access.editApplication(id, actor);
        undecided(lock(id));
        if (!Set.of("status").containsAll(input.keySet()))
            throw bad("Only a simulated payment status is accepted. Do not enter card or bank details.");
        String status = input.getOrDefault("status", "SIMULATED_PAID");
        if (!List.of("SIMULATED_PAID", "WAIVED").contains(status))
            throw bad("Choose SIMULATED_PAID or WAIVED.");
        if (status.equals("WAIVED"))
            access.requireRole(actor, "ADMIN", "ADVISOR");
        var existing = db.queryForList("SELECT * FROM application_payments WHERE application_id=?", id);
        if (!existing.isEmpty())
            return existing.get(0);
        BigDecimal fee = db.queryForObject(
                "SELECT p.fee FROM programs p JOIN applications a ON a.program_id=p.id WHERE a.id=?", BigDecimal.class,
                id);
        db.update(
                "INSERT INTO application_payments(application_id,amount,status,reference,recorded_by) VALUES(?,?,?,?,?)",
                id, status.equals("WAIVED") ? BigDecimal.ZERO : fee, status, "SIM-" + UUID.randomUUID(),
                actor.get("id"));
        return db.queryForMap("SELECT * FROM application_payments WHERE application_id=?", id);
    }

    public Map<String, Object> summary(long id, Map<String, Object> actor) {
        var a = access.application(id, actor);
        var result = new LinkedHashMap<String, Object>();
        result.put("payment", db.queryForList("SELECT * FROM application_payments WHERE application_id=?", id));
        result.put("intent", a.get("intent"));
        result.put("accepted_at", a.get("accepted_at"));
        result.put("letters", db.queryForList(
                "SELECT application_id,decision,created_at,printed_at,mailed_at FROM decision_letters WHERE application_id=?",
                id));
        result.put("transcripts", db.queryForList("SELECT * FROM education_transcripts WHERE application_id=?", id));
        if (List.of("ADMIN", "ADVISOR").contains(actor.get("role"))) {
            result.put("department_decision", a.get("department_decision"));
            result.put("notifications", db.queryForList(
                    "SELECT id,recipient,kind,subject,status,error_code,attempts,created_at,completed_at FROM notification_outbox WHERE application_id=? ORDER BY id",
                    id));
            result.put("admitted_students",
                    db.queryForList("SELECT * FROM admitted_students WHERE application_id=?", id));
            result.put("registrar",
                    db.queryForList("SELECT * FROM registrar_notifications WHERE application_id=?", id));
        }
        return result;
    }

    @Transactional
    public void associate(long id, Map<String, Object> actor, Map<String, String> input) {
        access.editApplication(id, actor);
        var a = lock(id);
        undecided(a);
        int index = Integer.parseInt(required(input, "education_index", 3));
        long document = Long.parseLong(required(input, "document_id", 20));
        var education = fields(a.get("details")).get("education");
        int count = education instanceof List<?> list ? list.size() : 1;
        if (index < 0 || index >= count)
            throw bad("Choose an existing education record.");
        if (db.queryForObject(
                "SELECT COUNT(*) FROM application_documents WHERE id=? AND application_id=? AND document_type='TRANSCRIPT'",
                Integer.class, document, id) != 1)
            throw bad("Choose a transcript belonging to this application.");
        db.update(
                "MERGE INTO education_transcripts(application_id,education_index,document_id) KEY(application_id,education_index,document_id) VALUES(?,?,?)",
                id, index, document);
    }

    @Transactional
    public void ready(long id, Map<String, Object> actor, Map<String, String> input) {
        staff(id, actor);
        var a = lock(id);
        undecided(a);
        if (!Set.of("SUBMITTED", "IN_REVIEW").contains(a.get("status")))
            throw bad("Submit the application before sending it for review.");
        validation.requireComplete(id, ((Number) a.get("program_id")).longValue(), fields(a.get("details")),
                "Application must pass submission completeness validation before entering review.");
        LocalDate due = LocalDate.parse(required(input, "due_date", 10));
        if (due.isBefore(LocalDate.now(ZoneId.of("America/Phoenix"))))
            throw bad("Review deadline cannot be in the past.");
        var reviewers = db.queryForList(
                "SELECT u.* FROM accounts u JOIN application_reviewers ar ON ar.account_id=u.id WHERE ar.application_id=? AND u.approved=TRUE",
                id);
        if (reviewers.isEmpty())
            throw bad("Assign at least one approved reviewer first.");
        db.update("UPDATE applications SET status='IN_REVIEW',updated_at=CURRENT_TIMESTAMP WHERE id=?", id);
        db.update(
                "UPDATE application_reviewers SET due_date=?,last_notified_at=CURRENT_TIMESTAMP WHERE application_id=?",
                due, id);
        for (var r : reviewers)
            mail.queue(id, ((Number) actor.get("id")).longValue(), r.get("email").toString(), "REVIEW_READY",
                    "Application ready for review", "Application #" + id + " is ready. Complete the review by " + due
                            + ". Assigned applications: " + base + "/#applications\nApplication: " + link(id));
    }

    @Transactional
    public Map<String, Object> remind(long id, Map<String, Object> actor) {
        staff(id, actor);
        undecided(lock(id));
        var rows = db.queryForList(
                "SELECT u.email,ar.account_id,ar.due_date,ar.last_notified_at FROM application_reviewers ar JOIN accounts u ON u.id=ar.account_id LEFT JOIN application_reviews r ON r.application_id=ar.application_id AND r.reviewer_id=ar.account_id WHERE ar.application_id=? AND ar.due_date<=? AND COALESCE(r.review_status,'NOT_STARTED')<>'COMPLETED' AND u.approved=TRUE",
                id, LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(7));
        int sent = 0;
        for (var r : rows) {
            if (r.get("last_notified_at") instanceof java.sql.Timestamp time
                    && time.toInstant().isAfter(Instant.now().minus(Duration.ofHours(24))))
                continue;
            mail.queue(id, ((Number) actor.get("id")).longValue(), r.get("email").toString(), "REVIEW_REMINDER",
                    "Review deadline reminder",
                    "Review for application #" + id + " is outstanding. Due: " + r.get("due_date") + ". " + link(id));
            db.update(
                    "UPDATE application_reviewers SET last_notified_at=CURRENT_TIMESTAMP WHERE application_id=? AND account_id=?",
                    id, r.get("account_id"));
            sent++;
        }
        return Map.of("queued", sent, "message",
                "Reminders cover incomplete reviews due within seven days or overdue; at most once per 24 hours.");
    }

    @Transactional
    public void department(long id, Map<String, Object> actor, Map<String, String> input) {
        staff(id, actor);
        var a = lock(id);
        undecided(a);
        if (!Set.of("SUBMITTED", "IN_REVIEW").contains(a.get("status")))
            throw bad("Submit the application first.");
        String decision = required(input, "decision", 20);
        if (!Set.of("RECOMMEND", "DENY", "DEFER").contains(decision))
            throw bad("Choose RECOMMEND, DENY or DEFER.");
        db.update("UPDATE applications SET department_decision=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", decision,
                id);
        for (var admin : db.queryForList("SELECT email FROM accounts WHERE role='ADMIN' AND approved=TRUE"))
            mail.queue(id, ((Number) actor.get("id")).longValue(), admin.get("email").toString(), "DEPARTMENT_DECISION",
                    "Department application recommendation",
                    "Department recommendation for #" + id + ": " + decision + ". " + link(id));
    }

    @Transactional
    public void formalDecision(long id, Map<String, Object> actor, String decision) {
        // Called within the final-decision transaction; the immutable letter snapshots
        // program particulars.
        var a = db.queryForMap(
                "SELECT a.*,p.name,p.level,p.college,p.description,p.contact,p.tuition_resident,p.tuition_nonresident,u.first_name,u.last_name,u.email FROM applications a JOIN programs p ON p.id=a.program_id JOIN accounts u ON u.id=a.account_id WHERE a.id=?",
                id);
        if ("DEFER".equals(decision)) {
            mail.applicant(id, actor, "DECISION", "Application deferred",
                    "Your application #" + id + " has been deferred. Contact " + a.get("contact") + ". " + link(id));
            return;
        }
        var f = fields(a.get("details"));
        String name = Objects.toString(f.get("full_name"), a.get("first_name") + " " + a.get("last_name"));
        String body = "University of Arizona — Graduate College\nOfficial "
                + ("ADMIT".equals(decision) ? "Offer of Admission" : "Admission Decision") + "\nDate: "
                + LocalDate.now(ZoneId.of("America/Phoenix")) + "\n\nDear " + name + ",\n\n"
                + ("ADMIT".equals(decision) ? "We are pleased to offer you admission to "
                        : "We regret that we cannot offer you admission to ")
                + a.get("name") + " (" + a.get("level") + "), " + a.get("college") + ".\nCampus: " + a.get("campus")
                + "\nTerm: " + a.get("term") + "\n" + a.get("description") + "\nResident tuition per credit: USD "
                + a.get("tuition_resident") + "\nNonresident tuition per credit: USD " + a.get("tuition_nonresident")
                + "\n\n"
                + ("ADMIT".equals(decision)
                        ? "Please sign in and record your agreement to accept this offer and intent to matriculate.\n"
                        : "")
                + "Program contact: " + a.get("contact") + "\nApplicant mailing address: "
                + Objects.toString(f.get("mailing_address"), "") + "\n\nGraduate College\n" + link(id);
        db.update("INSERT INTO decision_letters(application_id,decision,body,created_by) VALUES(?,?,?,?)", id, decision,
                body, actor.get("id"));
        mail.applicant(id, actor, "FORMAL_DECISION", "Official graduate admission decision", body);
    }

    @Transactional
    public Map<String, Object> accept(long id, Map<String, Object> actor, Map<String, String> input) {
        var a = access.application(id, actor);
        if (!List.of("STUDENT", "APPLICANT", "ADMIN").contains(actor.get("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        a = lock(id);
        if (!"ADMIT".equals(a.get("decision")))
            throw bad("Only admitted applicants can accept an offer.");
        if (!"true".equals(input.get("agreement")))
            throw bad("Explicit agreement to accept admission is required.");
        if (Boolean.TRUE.equals(a.get("intent")))
            return Map.of("intent", true, "existing", true);
        var account = db.queryForMap("SELECT * FROM accounts WHERE id=?", a.get("account_id"));
        String net = Objects.toString(account.get("net_id"), "");
        if (net.isBlank())
            net = "gdas" + account.get("id");
        // Synthetic NetIDs identify simulated admitted records, never claim to be
        // issued by UA.
        var f = fields(a.get("details"));
        boolean resident = Boolean.TRUE.equals(ApplicationValidationService.bool(f.get("tuition")));
        var p = db.queryForMap("SELECT * FROM programs WHERE id=?", a.get("program_id"));
        Object tuition = p.get(resident ? "tuition_resident" : "tuition_nonresident");
        if (tuition == null)
            throw bad("The program advisor must configure tuition before acceptance can be processed.");
        var snapshot = new LinkedHashMap<>(f);
        snapshot.put("net_id", net);
        snapshot.put("net_id_simulated", Objects.toString(account.get("net_id"), "").isBlank());
        snapshot.put("transcripts", db.queryForList(
                "SELECT id,file_name,document_type FROM application_documents WHERE application_id=? AND document_type='TRANSCRIPT'",
                id));
        snapshot.put("education_transcripts",
                db.queryForList("SELECT * FROM education_transcripts WHERE application_id=?", id));
        db.update(
                "INSERT INTO admitted_students(application_id,account_id,net_id,program_id,campus,term,tuition_per_unit,details) VALUES(?,?,?,?,?,?,?,?)",
                id, a.get("account_id"), net, a.get("program_id"), a.get("campus"), a.get("term"), tuition,
                encode(snapshot));
        var record = db.queryForMap("SELECT * FROM admitted_students WHERE application_id=?", id);
        db.update("INSERT INTO registrar_notifications(application_id,admitted_student_id,payload) VALUES(?,?,?)", id,
                record.get("id"),
                encode(Map.of("event", "INTENT_TO_MATRICULATE", "application_id", id, "student_id", record.get("id"),
                        "net_id", net, "program_id", a.get("program_id"), "campus", a.get("campus"), "term",
                        a.get("term"), "simulation", true)));
        db.update(
                "UPDATE applications SET intent=TRUE,accepted_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP WHERE id=?",
                id);
        db.update("INSERT INTO messages(application_id,body) VALUES(?,?)", id,
                "Your agreement was recorded: Intent to Matriculate. A simulated Registrar notification and admitted-student record were created.");
        mail.applicant(id, actor, "ACCEPTANCE", "Intent to matriculate recorded",
                "Your agreement to accept admission for " + p.get("name") + " was recorded. " + link(id));
        return Map.of("intent", true, "existing", false, "admitted_student_id", record.get("id"));
    }

    public Map<String, Object> letter(long id, Map<String, Object> actor) {
        access.application(id, actor);
        var rows = db.queryForList("SELECT * FROM decision_letters WHERE application_id=?", id);
        if (rows.isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    @Transactional
    public void letterAction(long id, Map<String, Object> actor, String action) {
        staff(id, actor);
        letter(id, actor);
        if (!Set.of("PRINTED", "MAILED").contains(action))
            throw bad("Choose PRINTED or MAILED.");
        db.update("UPDATE decision_letters SET " + (action.equals("PRINTED") ? "printed_at" : "mailed_at")
                + "=CURRENT_TIMESTAMP WHERE application_id=?", id);
    }

    public List<Map<String, Object>> conversation(long id, Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER");
        access.application(id, actor);
        if ("REVIEWER".equals(actor.get("role")))
            return db.queryForList(
                    "SELECT * FROM staff_messages WHERE application_id=? AND (sender_id=? OR recipient_id=?) ORDER BY id",
                    id, actor.get("id"), actor.get("id"));
        return db.queryForList("SELECT * FROM staff_messages WHERE application_id=? ORDER BY id", id);
    }

    @Transactional
    public void staffMessage(long id, Map<String, Object> actor, Map<String, String> input) {
        conversation(id, actor);
        long recipient = Long.parseLong(required(input, "recipient_id", 20));
        var target = db.queryForMap("SELECT * FROM accounts WHERE id=?", recipient);
        access.requireRole(target, "ADMIN", "ADVISOR", "REVIEWER");
        access.application(id, target);
        if ("REVIEWER".equals(actor.get("role")) && "REVIEWER".equals(target.get("role")))
            throw bad("Reviewers communicate with an advisor or administrator.");
        String body = required(input, "body", 4000);
        db.update("INSERT INTO staff_messages(application_id,sender_id,recipient_id,body) VALUES(?,?,?,?)", id,
                actor.get("id"), recipient, body);
        mail.queue(id, ((Number) actor.get("id")).longValue(), target.get("email").toString(), "STAFF_MESSAGE",
                "Private application message",
                "A private message is available for application #" + id + ". Sign in: " + link(id));
    }

    public List<Map<String, Object>> staffContacts(long id, Map<String, Object> actor) {
        conversation(id, actor);
        return db.queryForList(
                "SELECT DISTINCT u.id,u.username,u.role FROM accounts u WHERE u.approved=TRUE AND (u.role='ADMIN' OR (u.role='ADVISOR' AND EXISTS(SELECT 1 FROM program_advisors pa JOIN applications a ON a.program_id=pa.program_id WHERE pa.account_id=u.id AND a.id=?)) OR (u.role='REVIEWER' AND EXISTS(SELECT 1 FROM application_reviewers ar WHERE ar.account_id=u.id AND ar.application_id=?)))",
                id, id);
    }
}
