package edu.arizona.gdas;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.bad;

/** Manages Engineering scholarship creation, annual offerings, search, custom forms, and applications. */
@Service
public class ScholarshipService {
    public static final Set<String> FREQUENCIES = Set.of("ONE_TIME", "SEMESTER", "ANNUAL", "MULTI_YEAR");
    public static final Set<String> STATUSES = Set.of("OPEN", "CLOSED", "ARCHIVED");
    private static final Set<String> SEARCH_PARAMS = Set.of(
        "q", "award_year", "college", "frequency", "status", "min_amount", "max_amount", "open_only", "mine", "panel_only"
    );
    private static final Set<String> CREATE_FIELDS = Set.of(
        "name", "description", "selection_requirements", "contact_name", "contact_info",
        "amount", "disbursement_requirements", "frequency", "comments",
        "award_year", "max_awards", "deadline", "college", "status"
    );
    private static final ZoneId ARIZONA_ZONE = ZoneId.of("America/Phoenix");

    private final JdbcTemplate db;
    private final AccessControl access;
    private final ObjectMapper json;
    private final ProgramRequirementsService requirements;
    private final ApplicationValidationService validation;
    private final ScholarshipCommunicationService communications;
    private final ScholarshipPanelService panels;

    public ScholarshipService(
        JdbcTemplate db,
        AccessControl access,
        ObjectMapper json,
        ProgramRequirementsService requirements,
        ApplicationValidationService validation,
        ScholarshipCommunicationService communications,
        ScholarshipPanelService panels
    ) {
        this.db = db;
        this.access = access;
        this.json = json;
        this.requirements = requirements;
        this.validation = validation;
        this.communications = communications;
        this.panels = panels;
    }

    private void requireReader(Map<String, Object> actor) {
        if (actor.containsKey("invitation_id")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        access.requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR", "REVIEWER", "IT", "REFERENCE", "SPONSOR", "DONOR");
    }

    private void requireCreatorRole(Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "SPONSOR", "DONOR");
    }

    private void requireStaffRole(Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
    }

    private Map<String, Object> findScholarship(long id, boolean forUpdate) {
        var rows = db.queryForList(
            "SELECT s.*,u.username AS creator_username FROM scholarships s JOIN accounts u ON u.id=s.created_by WHERE s.id=?"
                + (forUpdate ? " FOR UPDATE" : ""),
            id
        );
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    private Map<String, Object> decorate(Map<String, Object> row, Map<String, Object> actor) {
        var result = new LinkedHashMap<>(row);
        result.put("question_definitions", requirements.decode(Objects.toString(row.get("question_definitions"), "[]")));
        result.put("required_documents", requirements.decode(Objects.toString(row.get("required_documents"), "[]")));
        int max = ((Number) row.get("max_awards")).intValue();
        int awarded = ((Number) row.get("awarded_count")).intValue();
        result.put("remaining_awards", Math.max(0, max - awarded));
        String role = Objects.toString(actor.get("role"), "");
        boolean isStaff = List.of("ADMIN", "ADVISOR").contains(role);
        boolean isOwner = actor.get("id").equals(row.get("created_by"));
        long scholarshipId = ((Number) row.get("id")).longValue();
        String panelRole = panels.membershipRole(scholarshipId, actor);
        result.put("can_edit", isStaff || (List.of("SPONSOR", "DONOR").contains(role) && isOwner));
        result.put("can_customize_form", isStaff);
        result.put("panel_size", panels.activePanelSize(scholarshipId));
        result.put("is_panel_member", panelRole != null);
        result.put("panel_role", panelRole);
        result.put("can_review_applications", panels.canViewApplications(scholarshipId, actor));
        result.put("can_finalize_selection", panels.canFinalizeSelection(scholarshipId, actor));
        return result;
    }

    public List<Map<String, Object>> search(Map<String, Object> actor, Map<String, String> filters) {
        requireReader(actor);
        if (filters.size() > 20) throw bad("Too many search filters.");
        for (var entry : filters.entrySet()) {
            if (!SEARCH_PARAMS.contains(entry.getKey())) throw bad("Unknown scholarship filter: " + entry.getKey());
            if (entry.getValue().length() > 500) throw bad("Search filter is too long.");
        }
        String keyword = filters.getOrDefault("q", "").trim().toLowerCase(Locale.ROOT);
        Integer awardYear = parseOptionalInt(filters.get("award_year"), 2000, 2100, "award_year");
        String college = filters.getOrDefault("college", "").trim().toLowerCase(Locale.ROOT);
        String frequency = filters.getOrDefault("frequency", "").trim();
        if (!frequency.isEmpty() && !FREQUENCIES.contains(frequency)) throw bad("Invalid scholarship frequency.");
        String status = filters.getOrDefault("status", "").trim();
        if (!status.isEmpty() && !STATUSES.contains(status)) throw bad("Invalid scholarship status.");
        BigDecimal minAmount = parseOptionalMoney(filters.get("min_amount"));
        BigDecimal maxAmount = parseOptionalMoney(filters.get("max_amount"));
        if (minAmount != null && maxAmount != null && minAmount.compareTo(maxAmount) > 0) {
            throw bad("Minimum amount cannot exceed maximum amount.");
        }
        boolean openOnly = "true".equalsIgnoreCase(filters.getOrDefault("open_only", "").trim());
        boolean mineOnly = "true".equalsIgnoreCase(filters.getOrDefault("mine", "").trim());
        boolean panelOnly = "true".equalsIgnoreCase(filters.getOrDefault("panel_only", "").trim());
        LocalDate today = LocalDate.now(ARIZONA_ZONE);

        var rows = db.queryForList(
            "SELECT s.*,u.username AS creator_username FROM scholarships s JOIN accounts u ON u.id=s.created_by "
                + "ORDER BY s.award_year DESC, s.deadline ASC, s.id DESC"
        );
        var result = new ArrayList<Map<String, Object>>();
        for (var row : rows) {
            if (awardYear != null && ((Number) row.get("award_year")).intValue() != awardYear) continue;
            if (!college.isEmpty() && !Objects.toString(row.get("college"), "").toLowerCase(Locale.ROOT).contains(college)) continue;
            if (!frequency.isEmpty() && !frequency.equals(row.get("frequency"))) continue;
            if (!status.isEmpty() && !status.equals(row.get("status"))) continue;
            BigDecimal amount = (BigDecimal) row.get("amount");
            if (minAmount != null && amount.compareTo(minAmount) < 0) continue;
            if (maxAmount != null && amount.compareTo(maxAmount) > 0) continue;
            if (mineOnly && !actor.get("id").equals(row.get("created_by"))) continue;
            if (panelOnly && panels.membershipRole(((Number) row.get("id")).longValue(), actor) == null) continue;
            if (openOnly) {
                LocalDate deadline = ((Date) row.get("deadline")).toLocalDate();
                int max = ((Number) row.get("max_awards")).intValue();
                int awarded = ((Number) row.get("awarded_count")).intValue();
                if (!"OPEN".equals(row.get("status")) || deadline.isBefore(today) || awarded >= max) continue;
            }
            if (!keyword.isEmpty() && !matchesKeyword(row, keyword)) continue;
            result.add(decorate(row, actor));
        }
        return result;
    }

    private boolean matchesKeyword(Map<String, Object> row, String keyword) {
        for (String key : List.of("name", "description", "selection_requirements", "disbursement_requirements", "college", "contact_name", "comments", "custom_instructions")) {
            if (Objects.toString(row.get(key), "").toLowerCase(Locale.ROOT).contains(keyword)) return true;
        }
        return false;
    }

    public Map<String, Object> get(Map<String, Object> actor, long id) {
        requireReader(actor);
        return decorate(findScholarship(id, false), actor);
    }

    public List<Map<String, Object>> annualSummary(Map<String, Object> actor) {
        requireCreatorRole(actor);
        return db.queryForList(
            "SELECT award_year, "
                + "COUNT(*) AS total_scholarships, "
                + "SUM(CASE WHEN status='OPEN' THEN 1 ELSE 0 END) AS open_scholarships, "
                + "SUM(CASE WHEN status='CLOSED' THEN 1 ELSE 0 END) AS closed_scholarships, "
                + "SUM(CASE WHEN status='ARCHIVED' THEN 1 ELSE 0 END) AS archived_scholarships, "
                + "COALESCE(SUM(max_awards),0) AS total_award_slots, "
                + "COALESCE(SUM(awarded_count),0) AS awarded_slots, "
                + "COALESCE(SUM(max_awards - awarded_count),0) AS remaining_slots, "
                + "COALESCE(SUM(amount * max_awards),0) AS total_funding "
                + "FROM scholarships GROUP BY award_year ORDER BY award_year DESC"
        );
    }

    @Transactional
    public Map<String, Object> create(Map<String, Object> actor, Map<String, Object> input) {
        requireCreatorRole(actor);
        if (!CREATE_FIELDS.containsAll(input.keySet())) throw bad("Unknown scholarship field.");
        String name = requiredText(input.get("name"), "name", 200);
        String description = requiredText(input.get("description"), "description", 4000);
        String selection = requiredText(input.get("selection_requirements"), "selection_requirements", 4000);
        String contactName = requiredText(input.get("contact_name"), "contact_name", 200);
        String contactInfo = requiredText(input.get("contact_info"), "contact_info", 400);
        BigDecimal amount = requiredMoney(input.get("amount"));
        String disbursement = requiredText(input.get("disbursement_requirements"), "disbursement_requirements", 4000);
        String frequency = requiredText(input.get("frequency"), "frequency", 40);
        if (!FREQUENCIES.contains(frequency)) throw bad("Choose ONE_TIME, SEMESTER, ANNUAL, or MULTI_YEAR.");
        String comments = optionalText(input.get("comments"), 4000, "");
        int awardYear = requiredInt(input.get("award_year"), 2000, 2100, "award_year");
        int maxAwards = input.containsKey("max_awards") && !Objects.toString(input.get("max_awards"), "").isBlank()
            ? requiredInt(input.get("max_awards"), 1, 10000, "max_awards") : 1;
        LocalDate deadline = LocalDate.parse(requiredText(input.get("deadline"), "deadline", 10));
        String college = input.containsKey("college") && !Objects.toString(input.get("college"), "").isBlank()
            ? requiredText(input.get("college"), "college", 200) : "Engineering";
        String status = input.containsKey("status") && !Objects.toString(input.get("status"), "").isBlank()
            ? requiredText(input.get("status"), "status", 20) : "OPEN";
        if (!STATUSES.contains(status)) throw bad("Choose OPEN, CLOSED, or ARCHIVED.");

        var key = new GeneratedKeyHolder();
        long actorId = ((Number) actor.get("id")).longValue();
        db.update(c -> {
            var ps = c.prepareStatement(
                "INSERT INTO scholarships(created_by,college,name,description,selection_requirements,contact_name,contact_info,amount,disbursement_requirements,frequency,comments,award_year,max_awards,deadline,status) "
                    + "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                new String[]{"id"}
            );
            ps.setLong(1, actorId);
            ps.setString(2, college);
            ps.setString(3, name);
            ps.setString(4, description);
            ps.setString(5, selection);
            ps.setString(6, contactName);
            ps.setString(7, contactInfo);
            ps.setBigDecimal(8, amount);
            ps.setString(9, disbursement);
            ps.setString(10, frequency);
            ps.setString(11, comments);
            ps.setInt(12, awardYear);
            ps.setInt(13, maxAwards);
            ps.setDate(14, Date.valueOf(deadline));
            ps.setString(15, status);
            return ps;
        }, key);
        return get(actor, Objects.requireNonNull(key.getKey()).longValue());
    }

    @Transactional
    public Map<String, Object> update(Map<String, Object> actor, long id, Map<String, Object> input) {
        requireCreatorRole(actor);
        var existing = findScholarship(id, true);
        boolean isStaff = List.of("ADMIN", "ADVISOR").contains(actor.get("role"));
        if (!isStaff && !actor.get("id").equals(existing.get("created_by"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!CREATE_FIELDS.containsAll(input.keySet())) throw bad("Unknown scholarship field.");

        var merged = new LinkedHashMap<String, Object>(existing);
        merged.putAll(input);
        String name = requiredText(merged.get("name"), "name", 200);
        String description = requiredText(merged.get("description"), "description", 4000);
        String selection = requiredText(merged.get("selection_requirements"), "selection_requirements", 4000);
        String contactName = requiredText(merged.get("contact_name"), "contact_name", 200);
        String contactInfo = requiredText(merged.get("contact_info"), "contact_info", 400);
        BigDecimal amount = requiredMoney(merged.get("amount"));
        String disbursement = requiredText(merged.get("disbursement_requirements"), "disbursement_requirements", 4000);
        String frequency = requiredText(merged.get("frequency"), "frequency", 40);
        if (!FREQUENCIES.contains(frequency)) throw bad("Choose ONE_TIME, SEMESTER, ANNUAL, or MULTI_YEAR.");
        String comments = optionalText(merged.get("comments"), 4000, "");
        int awardYear = requiredInt(merged.get("award_year"), 2000, 2100, "award_year");
        int maxAwards = requiredInt(merged.get("max_awards"), 1, 10000, "max_awards");
        int awardedCount = ((Number) existing.get("awarded_count")).intValue();
        if (maxAwards < awardedCount) throw bad("Maximum awards cannot be less than already awarded count (" + awardedCount + ").");
        LocalDate deadline = LocalDate.parse(requiredText(merged.get("deadline"), "deadline", 10));
        String college = requiredText(merged.get("college"), "college", 200);
        String status = requiredText(merged.get("status"), "status", 20);
        if (!STATUSES.contains(status)) throw bad("Choose OPEN, CLOSED, or ARCHIVED.");

        db.update(
            "UPDATE scholarships SET college=?,name=?,description=?,selection_requirements=?,contact_name=?,contact_info=?,"
                + "amount=?,disbursement_requirements=?,frequency=?,comments=?,award_year=?,max_awards=?,deadline=?,status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",
            college, name, description, selection, contactName, contactInfo,
            amount, disbursement, frequency, comments, awardYear, maxAwards, Date.valueOf(deadline), status, id
        );
        return get(actor, id);
    }

    public Map<String, Object> readForm(Map<String, Object> actor, long id) {
        requireReader(actor);
        var s = findScholarship(id, false);
        var form = new LinkedHashMap<String, Object>();
        form.put("scholarship_id", s.get("id"));
        form.put("name", s.get("name"));
        form.put("college", s.get("college"));
        form.put("award_year", s.get("award_year"));
        form.put("deadline", s.get("deadline"));
        form.put("status", s.get("status"));
        form.put("custom_instructions", s.get("custom_instructions"));
        form.put("required_documents", requirements.decode(Objects.toString(s.get("required_documents"), "[]")));
        form.put("question_definitions", requirements.decode(Objects.toString(s.get("question_definitions"), "[]")));
        return form;
    }

    @Transactional
    public Map<String, Object> updateForm(Map<String, Object> actor, long id, Map<String, Object> input) {
        requireStaffRole(actor);
        var existing = findScholarship(id, true);
        if (!Set.of("custom_instructions", "required_documents", "question_definitions").containsAll(input.keySet())) {
            throw bad("Unknown scholarship form field.");
        }
        String instructions = input.containsKey("custom_instructions")
            ? optionalText(input.get("custom_instructions"), 4000, "")
            : Objects.toString(existing.get("custom_instructions"), "");
        Object docs = input.containsKey("required_documents")
            ? input.get("required_documents")
            : requirements.decode(Objects.toString(existing.get("required_documents"), "[]"));
        requirements.validateRequiredDocuments(docs);
        Object questions = input.containsKey("question_definitions")
            ? input.get("question_definitions")
            : requirements.decode(Objects.toString(existing.get("question_definitions"), "[]"));
        requirements.validateQuestionDefinitions(questions, Set.of("requires_funding"));

        db.update(
            "UPDATE scholarships SET custom_instructions=?,required_documents=?,question_definitions=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",
            instructions,
            requirements.encode(docs, 1000),
            requirements.encode(questions, 16000),
            id
        );
        return readForm(actor, id);
    }

    @Transactional
    public Map<String, Object> apply(Map<String, Object> actor, long scholarshipId) {
        access.requireRole(actor, "STUDENT", "APPLICANT");
        var scholarship = findScholarship(scholarshipId, true);
        var existing = db.queryForList(
            "SELECT id FROM scholarship_applications WHERE scholarship_id=? AND account_id=?",
            Long.class,
            scholarshipId,
            actor.get("id")
        );
        if (!existing.isEmpty()) return Map.of("id", existing.get(0), "existing", true);
        ensureOpenForApplication(scholarship);
        var key = new GeneratedKeyHolder();
        long actorId = ((Number) actor.get("id")).longValue();
        db.update(c -> {
            var ps = c.prepareStatement(
                "INSERT INTO scholarship_applications(scholarship_id,account_id) VALUES(?,?)",
                new String[]{"id"}
            );
            ps.setLong(1, scholarshipId);
            ps.setLong(2, actorId);
            return ps;
        }, key);
        return Map.of("id", Objects.requireNonNull(key.getKey()).longValue(), "existing", false);
    }

    public List<Map<String, Object>> myApplications(Map<String, Object> actor) {
        access.requireRole(actor, "STUDENT", "APPLICANT");
        return db.queryForList(
            "SELECT sa.*,s.name AS scholarship_name,s.college,s.award_year,s.amount,s.deadline,s.status AS scholarship_status "
                + "FROM scholarship_applications sa JOIN scholarships s ON s.id=sa.scholarship_id "
                + "WHERE sa.account_id=? ORDER BY sa.updated_at DESC, sa.id DESC",
            actor.get("id")
        );
    }

    public List<Map<String, Object>> scholarshipApplications(Map<String, Object> actor, long scholarshipId) {
        findScholarship(scholarshipId, false);
        if (!panels.canViewApplications(scholarshipId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        boolean reviewerOnly = "REVIEWER".equals(actor.get("role"));
        String sql = "SELECT sa.*,u.username,u.first_name,u.last_name,u.email AS account_email,d.username AS decided_by_username "
            + "FROM scholarship_applications sa "
            + "JOIN accounts u ON u.id=sa.account_id "
            + "LEFT JOIN accounts d ON d.id=sa.decided_by "
            + "WHERE sa.scholarship_id=?"
            + (reviewerOnly ? " AND sa.status<>'IN_PROCESS'" : "")
            + " ORDER BY sa.id DESC";
        var rows = db.queryForList(sql, scholarshipId);
        for (var row : rows) {
            long appId = ((Number) row.get("id")).longValue();
            row.put("panel_review_summary", panels.summarizeApplicationReviews(scholarshipId, appId));
        }
        return rows;
    }

    public Map<String, Object> getApplication(Map<String, Object> actor, long appId) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER", "STUDENT", "APPLICANT");
        var rows = db.queryForList(
            "SELECT sa.*,s.name AS scholarship_name,s.college,s.award_year,s.amount,s.deadline,s.status AS scholarship_status,"
                + "s.custom_instructions,s.required_documents,s.question_definitions,d.username AS decided_by_username "
                + "FROM scholarship_applications sa JOIN scholarships s ON s.id=sa.scholarship_id "
                + "LEFT JOIN accounts d ON d.id=sa.decided_by WHERE sa.id=?",
            appId
        );
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var app = new LinkedHashMap<>(rows.get(0));
        if (List.of("STUDENT", "APPLICANT").contains(actor.get("role")) && !actor.get("id").equals(app.get("account_id"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if ("REVIEWER".equals(actor.get("role"))) {
            long scholarshipId = ((Number) app.get("scholarship_id")).longValue();
            if (panels.membershipRole(scholarshipId, actor) == null || "IN_PROCESS".equals(app.get("status"))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
        }
        app.put("required_documents", requirements.decode(Objects.toString(app.get("required_documents"), "[]")));
        app.put("question_definitions", requirements.decode(Objects.toString(app.get("question_definitions"), "[]")));
        return app;
    }

    @Transactional
    public void saveApplication(Map<String, Object> actor, long appId, Map<String, Object> input) {
        var app = loadEditableApplication(actor, appId);
        if (List.of("AWARDED", "NOT_SELECTED").contains(app.get("status"))) {
            throw bad("Scholarship application already has an award decision.");
        }
        validation.serialize(input);
        var fields = decodeDetails(app.get("details"));
        fields.putAll(input);
        String details = validation.serialize(fields);
        db.update("UPDATE scholarship_applications SET details=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", details, appId);
    }

    @Transactional
    public Map<String, Object> submitApplication(Map<String, Object> actor, long appId, Map<String, Object> submittedFields) {
        access.requireRole(actor, "STUDENT", "APPLICANT");
        var app = loadEditableApplication(actor, appId);
        if (!"IN_PROCESS".equals(app.get("status"))) throw bad("Only in-progress scholarship applications can be submitted.");
        var scholarship = findScholarship(((Number) app.get("scholarship_id")).longValue(), true);
        ensureOpenForApplication(scholarship);

        var fields = decodeDetails(app.get("details"));
        if (submittedFields != null) {
            validation.serialize(submittedFields);
            fields.putAll(submittedFields);
        }
        String details = validation.serialize(fields);
        validateScholarshipApplication(scholarship, fields);

        Timestamp now = Timestamp.from(Instant.now());
        int updated = db.update(
            "UPDATE scholarship_applications SET details=?,status='SUBMITTED',submitted_at=?,updated_at=? WHERE id=? AND status='IN_PROCESS'",
            details, now, now, appId
        );
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Scholarship application changed before submission.");
        long scholarshipId = ((Number) scholarship.get("id")).longValue();
        communications.notifySponsorsOnSubmission(scholarshipId, actor);
        return Map.of(
            "application_id", appId,
            "scholarship_id", scholarshipId,
            "scholarship_name", scholarship.get("name"),
            "status", "SUBMITTED",
            "submitted_at", now.toInstant().toString()
        );
    }

    @Transactional
    public Map<String, Object> decideApplication(Map<String, Object> actor, long appId, Map<String, String> input) {
        if (!Set.of("decision", "decision_rationale").containsAll(input.keySet())) {
            throw bad("Unknown scholarship decision field.");
        }
        var rows = db.queryForList("SELECT * FROM scholarship_applications WHERE id=? FOR UPDATE", appId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var app = rows.get(0);
        long scholarshipId = ((Number) app.get("scholarship_id")).longValue();
        panels.requireCanFinalizeSelection(scholarshipId, actor);

        String current = Objects.toString(app.get("status"), "");
        if ("IN_PROCESS".equals(current)) throw bad("Submit the scholarship application before recording a decision.");
        String decision = requiredText(input.get("decision"), "decision", 30);
        if (!Set.of("AWARDED", "NOT_SELECTED").contains(decision)) throw bad("Choose AWARDED or NOT_SELECTED.");
        String rationale = optionalText(input.get("decision_rationale"), 2000, Objects.toString(app.get("decision_rationale"), ""));
        if (decision.equals(app.get("status")) && rationale.equals(Objects.toString(app.get("decision_rationale"), ""))) {
            return Map.of("id", appId, "status", decision);
        }

        var scholarship = findScholarship(scholarshipId, true);
        int max = ((Number) scholarship.get("max_awards")).intValue();
        int awarded = ((Number) scholarship.get("awarded_count")).intValue();
        if ("AWARDED".equals(decision) && !"AWARDED".equals(current)) {
            if ("ARCHIVED".equals(scholarship.get("status"))) throw bad("Archived scholarships cannot grant new awards.");
            if (awarded >= max) throw bad("All award slots for this scholarship year have already been awarded.");
            db.update("UPDATE scholarships SET awarded_count=awarded_count+1,updated_at=CURRENT_TIMESTAMP WHERE id=?", scholarshipId);
        } else if ("NOT_SELECTED".equals(decision) && "AWARDED".equals(current)) {
            if ("DISBURSED".equals(app.get("disbursement_status"))) {
                throw bad("Cannot reverse an award after funds have already been disbursed.");
            }
            db.update("UPDATE scholarships SET awarded_count=CASE WHEN awarded_count>0 THEN awarded_count-1 ELSE 0 END,updated_at=CURRENT_TIMESTAMP WHERE id=?", scholarshipId);
        }
        if ("NOT_SELECTED".equals(decision)) {
            db.update(
                "UPDATE scholarship_applications SET status=?,decided_by=?,decided_at=CURRENT_TIMESTAMP,decision_rationale=?,"
                    + "disbursement_status='PENDING_DISBURSEMENT',disbursement_reference='',disbursement_notes='',disbursed_at=NULL,"
                    + "updated_at=CURRENT_TIMESTAMP WHERE id=?",
                decision, actor.get("id"), rationale, appId
            );
        } else {
            db.update(
                "UPDATE scholarship_applications SET status=?,decided_by=?,decided_at=CURRENT_TIMESTAMP,decision_rationale=?,"
                    + "disbursement_status=CASE WHEN disbursement_status IS NULL OR disbursement_status='' THEN 'PENDING_DISBURSEMENT' ELSE disbursement_status END,"
                    + "updated_at=CURRENT_TIMESTAMP WHERE id=?",
                decision, actor.get("id"), rationale, appId
            );
        }
        return Map.of("id", appId, "status", decision);
    }

    private Map<String, Object> loadEditableApplication(Map<String, Object> actor, long appId) {
        access.requireRole(actor, "ADMIN", "ADVISOR", "STUDENT", "APPLICANT");
        var rows = db.queryForList("SELECT * FROM scholarship_applications WHERE id=? FOR UPDATE", appId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var app = rows.get(0);
        if (List.of("STUDENT", "APPLICANT").contains(actor.get("role")) && !actor.get("id").equals(app.get("account_id"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return app;
    }

    private void ensureOpenForApplication(Map<String, Object> scholarship) {
        if (!"OPEN".equals(scholarship.get("status"))) throw bad("This scholarship is not currently open for applications.");
        LocalDate deadline = ((Date) scholarship.get("deadline")).toLocalDate();
        if (deadline.isBefore(LocalDate.now(ARIZONA_ZONE))) throw bad("This scholarship deadline has passed.");
        int max = ((Number) scholarship.get("max_awards")).intValue();
        int awarded = ((Number) scholarship.get("awarded_count")).intValue();
        if (awarded >= max) throw bad("All awards for this scholarship year have already been filled.");
    }

    private void validateScholarshipApplication(Map<String, Object> scholarship, Map<String, Object> fields) {
        List<ApplicationValidationService.FieldError> errors = new ArrayList<>();
        for (String key : List.of("full_name", "email", "major", "statement")) {
            ApplicationValidationService.requireText(fields, key, key, errors);
        }
        String email = ApplicationValidationService.text(fields.get("email"));
        if (!email.isBlank() && !EmailAddressValidator.isValid(email)) {
            errors.add(new ApplicationValidationService.FieldError("email", "Email must be a valid email address."));
        }
        if (ApplicationValidationService.bool(fields.get("requires_funding")) == null) {
            errors.add(new ApplicationValidationService.FieldError("requires_funding", "Choose true or false."));
        }
        try {
            Object gpa = fields.get("gpa");
            if (!(gpa instanceof Number) && !(gpa instanceof String)) throw new NumberFormatException();
            BigDecimal g = ProgramRequirementsService.decimal(gpa);
            if (g.signum() < 0 || g.compareTo(new BigDecimal("100")) > 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            errors.add(new ApplicationValidationService.FieldError("gpa", "Provide a valid GPA between 0 and 100."));
        }

        List<Map<String, Object>> questions;
        List<String> requiredDocs;
        try {
            questions = json.readValue(Objects.toString(scholarship.get("question_definitions"), "[]"), new TypeReference<List<Map<String, Object>>>() {});
            requiredDocs = json.readValue(Objects.toString(scholarship.get("required_documents"), "[]"), new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored scholarship form configuration.", e);
        }
        validation.validateQuestionAnswers(questions, fields, errors);

        Object docsObj = fields.get("documents");
        Map<?, ?> docsMap = docsObj instanceof Map<?, ?> m ? m : Map.of();
        for (String type : requiredDocs) {
            if (ApplicationValidationService.text(docsMap.get(type)).isBlank()) {
                errors.add(new ApplicationValidationService.FieldError("documents." + type, "Provide " + type + " document details or link."));
            }
        }
        if (!errors.isEmpty()) {
            throw new ApplicationValidationService.ValidationException("Please correct the scholarship application fields listed below.", errors);
        }
    }

    private Map<String, Object> decodeDetails(Object raw) {
        try {
            return json.readValue(Objects.toString(raw, "{}"), new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("Invalid stored scholarship application JSON", e);
        }
    }

    private static String requiredText(Object value, String field, int max) {
        String text = Objects.toString(value, "").trim();
        if (text.isEmpty() || text.length() > max) throw bad("Provide a valid " + field + " (maximum " + max + " characters).");
        return text;
    }

    private static String optionalText(Object value, int max, String fallback) {
        if (value == null) return fallback;
        String text = value.toString().trim();
        if (text.length() > max) throw bad("Text exceeds maximum length of " + max + " characters.");
        return text;
    }

    private static BigDecimal requiredMoney(Object value) {
        if (value == null || value.toString().isBlank()) throw bad("Provide a valid scholarship amount.");
        try {
            var amount = new BigDecimal(value.toString().trim()).setScale(2, java.math.RoundingMode.UNNECESSARY);
            if (amount.signum() < 0 || amount.compareTo(new BigDecimal("99999999.99")) > 0) throw bad("Invalid scholarship amount.");
            return amount;
        } catch (NumberFormatException | ArithmeticException e) {
            throw bad("Scholarship amount must be a nonnegative amount with at most two decimal places.");
        }
    }

    private static BigDecimal parseOptionalMoney(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            var amount = new BigDecimal(raw.trim());
            if (amount.signum() < 0) throw bad("Amount filter cannot be negative.");
            return amount;
        } catch (NumberFormatException e) {
            throw bad("Invalid amount filter.");
        }
    }

    private static int requiredInt(Object value, int min, int max, String field) {
        if (value == null || value.toString().isBlank()) throw bad("Provide a valid " + field + ".");
        try {
            int n = Integer.parseInt(value.toString().trim());
            if (n < min || n > max) throw new NumberFormatException();
            return n;
        } catch (NumberFormatException e) {
            throw bad(field + " must be an integer between " + min + " and " + max + ".");
        }
    }

    private static Integer parseOptionalInt(String raw, int min, int max, String field) {
        if (raw == null || raw.isBlank()) return null;
        return requiredInt(raw, min, max, field);
    }
}
