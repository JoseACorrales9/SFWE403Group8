package edu.arizona.gdas;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.bad;

/** Manages designated scholarship review panels, panel evaluations, and panel final selection (8.5.6). */
@Service
public class ScholarshipPanelService {
    public static final Set<String> PANEL_ROLES = Set.of("CHAIR", "MEMBER");
    public static final Set<String> PANEL_RECOMMENDATIONS = Set.of("SELECT", "ALTERNATE", "DO_NOT_SELECT");
    private static final Set<String> ELIGIBLE_ACCOUNT_ROLES = Set.of("ADMIN", "ADVISOR", "REVIEWER");

    private final JdbcTemplate db;
    private final AccessControl access;

    public ScholarshipPanelService(JdbcTemplate db, AccessControl access) {
        this.db = db;
        this.access = access;
    }

    public List<Map<String, Object>> candidates(Map<String, Object> actor) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        return db.queryForList(
            "SELECT id,username,first_name,last_name,email,role FROM accounts "
                + "WHERE approved=TRUE AND failures<5 AND role IN ('ADMIN','ADVISOR','REVIEWER') "
                + "ORDER BY LOWER(last_name), LOWER(first_name), LOWER(username)"
        );
    }

    public String membershipRole(long scholarshipId, Map<String, Object> actor) {
        if (!Boolean.TRUE.equals(actor.get("approved"))
            || ((Number) actor.get("failures")).intValue() >= 5
            || !ELIGIBLE_ACCOUNT_ROLES.contains(actor.get("role"))) {
            return null;
        }
        var rows = db.queryForList(
            "SELECT srp.panel_role FROM scholarship_review_panel srp "
                + "JOIN accounts a ON a.id=srp.account_id "
                + "WHERE srp.scholarship_id=? AND srp.account_id=? "
                + "AND a.approved=TRUE AND a.failures<5 AND a.role IN ('ADMIN','ADVISOR','REVIEWER')",
            String.class,
            scholarshipId,
            actor.get("id")
        );
        return rows.isEmpty() ? null : rows.get(0);
    }

    public int activePanelSize(long scholarshipId) {
        Integer count = db.queryForObject(
            "SELECT COUNT(*) FROM scholarship_review_panel srp "
                + "JOIN accounts a ON a.id=srp.account_id "
                + "WHERE srp.scholarship_id=? AND a.approved=TRUE AND a.failures<5 AND a.role IN ('ADMIN','ADVISOR','REVIEWER')",
            Integer.class,
            scholarshipId
        );
        return count == null ? 0 : count;
    }

    public boolean hasChair(long scholarshipId) {
        Integer count = db.queryForObject(
            "SELECT COUNT(*) FROM scholarship_review_panel srp "
                + "JOIN accounts a ON a.id=srp.account_id "
                + "WHERE srp.scholarship_id=? AND srp.panel_role='CHAIR' "
                + "AND a.approved=TRUE AND a.failures<5 AND a.role IN ('ADMIN','ADVISOR','REVIEWER')",
            Integer.class,
            scholarshipId
        );
        return count != null && count > 0;
    }

    public boolean canViewApplications(long scholarshipId, Map<String, Object> actor) {
        if (!Boolean.TRUE.equals(actor.get("approved")) || ((Number) actor.get("failures")).intValue() >= 5) {
            return false;
        }
        if (List.of("ADMIN", "ADVISOR").contains(actor.get("role"))) {
            return true;
        }
        return "REVIEWER".equals(actor.get("role")) && membershipRole(scholarshipId, actor) != null;
    }

    public boolean canFinalizeSelection(long scholarshipId, Map<String, Object> actor) {
        if (!Boolean.TRUE.equals(actor.get("approved")) || ((Number) actor.get("failures")).intValue() >= 5) {
            return false;
        }
        String role = Objects.toString(actor.get("role"), "");
        if (!ELIGIBLE_ACCOUNT_ROLES.contains(role)) {
            return false;
        }
        int panelSize = activePanelSize(scholarshipId);
        if (panelSize == 0) {
            return List.of("ADMIN", "ADVISOR").contains(role);
        }
        if ("ADMIN".equals(role)) {
            return true;
        }
        String memberRole = membershipRole(scholarshipId, actor);
        if (memberRole == null) {
            return false;
        }
        return !hasChair(scholarshipId) || "CHAIR".equals(memberRole);
    }

    public void requireCanFinalizeSelection(long scholarshipId, Map<String, Object> actor) {
        if (!canFinalizeSelection(scholarshipId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    public Map<String, Object> getPanel(Map<String, Object> actor, long scholarshipId) {
        requireScholarshipExists(scholarshipId, false);
        if (!canViewApplications(scholarshipId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var members = db.queryForList(
            "SELECT srp.scholarship_id,srp.account_id,srp.panel_role,srp.assigned_by,srp.created_at,"
                + "a.username,a.first_name,a.last_name,a.email,a.role AS account_role,"
                + "ab.username AS assigned_by_username "
                + "FROM scholarship_review_panel srp "
                + "JOIN accounts a ON a.id=srp.account_id "
                + "JOIN accounts ab ON ab.id=srp.assigned_by "
                + "WHERE srp.scholarship_id=? AND a.approved=TRUE AND a.failures<5 AND a.role IN ('ADMIN','ADVISOR','REVIEWER') "
                + "ORDER BY CASE WHEN srp.panel_role='CHAIR' THEN 0 ELSE 1 END, LOWER(a.username)",
            scholarshipId
        );
        var result = new LinkedHashMap<String, Object>();
        result.put("scholarship_id", scholarshipId);
        result.put("has_chair", hasChair(scholarshipId));
        result.put("members", members);
        return result;
    }

    @Transactional
    public Map<String, Object> assignMember(Map<String, Object> actor, long scholarshipId, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        requireScholarshipExists(scholarshipId, true);
        if (!Set.of("account_id", "panel_role").containsAll(input.keySet())) {
            throw bad("Unknown review panel assignment field.");
        }
        long accountId = parseLongId(input.get("account_id"), "account_id");
        String panelRole = Objects.toString(input.get("panel_role"), "MEMBER").trim();
        if (panelRole.isEmpty()) panelRole = "MEMBER";
        if (!PANEL_ROLES.contains(panelRole)) {
            throw bad("Choose CHAIR or MEMBER for panel_role.");
        }

        var targets = db.queryForList("SELECT id,role,approved,failures FROM accounts WHERE id=? FOR UPDATE", accountId);
        if (targets.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account does not exist.");
        var target = targets.get(0);
        if (!Boolean.TRUE.equals(target.get("approved"))
            || ((Number) target.get("failures")).intValue() >= 5
            || !ELIGIBLE_ACCOUNT_ROLES.contains(target.get("role"))) {
            throw bad("Assign an active approved REVIEWER, ADVISOR, or ADMIN account to the review panel.");
        }

        db.update(
            "MERGE INTO scholarship_review_panel(scholarship_id,account_id,panel_role,assigned_by,created_at) "
                + "KEY(scholarship_id,account_id) VALUES(?,?,?,?,CURRENT_TIMESTAMP)",
            scholarshipId, accountId, panelRole, actor.get("id")
        );
        return getPanel(actor, scholarshipId);
    }

    @Transactional
    public void removeMember(Map<String, Object> actor, long scholarshipId, long accountId) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        requireScholarshipExists(scholarshipId, true);
        if (db.update("DELETE FROM scholarship_review_panel WHERE scholarship_id=? AND account_id=?", scholarshipId, accountId) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    public Map<String, Object> getPanelReviews(Map<String, Object> actor, long appId) {
        var app = loadApplication(appId, false);
        long scholarshipId = ((Number) app.get("scholarship_id")).longValue();
        if (!canViewApplications(scholarshipId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if ("REVIEWER".equals(actor.get("role")) && "IN_PROCESS".equals(app.get("status"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var reviews = db.queryForList(
            "SELECT r.scholarship_application_id,r.reviewer_id,r.recommendation,r.score,r.comments,r.updated_at,"
                + "a.username,a.first_name,a.last_name,a.role AS account_role,srp.panel_role "
                + "FROM scholarship_panel_reviews r "
                + "JOIN accounts a ON a.id=r.reviewer_id "
                + "LEFT JOIN scholarship_review_panel srp ON srp.scholarship_id=? AND srp.account_id=r.reviewer_id "
                + "WHERE r.scholarship_application_id=? ORDER BY r.updated_at DESC, LOWER(a.username)",
            scholarshipId, appId
        );
        var result = new LinkedHashMap<String, Object>();
        result.put("application_id", appId);
        result.put("scholarship_id", scholarshipId);
        result.put("summary", summarizeReviews(activePanelSize(scholarshipId), reviews));
        result.put("reviews", reviews);
        return result;
    }

    public Map<String, Object> summarizeApplicationReviews(long scholarshipId, long appId) {
        var reviews = db.queryForList(
            "SELECT recommendation,score FROM scholarship_panel_reviews WHERE scholarship_application_id=?",
            appId
        );
        return summarizeReviews(activePanelSize(scholarshipId), reviews);
    }

    @Transactional
    public Map<String, Object> submitPanelReview(Map<String, Object> actor, long appId, Map<String, Object> input) {
        if (!Set.of("recommendation", "score", "comments").containsAll(input.keySet())) {
            throw bad("Unknown panel review field.");
        }
        var app = loadApplication(appId, true);
        long scholarshipId = ((Number) app.get("scholarship_id")).longValue();
        var scholarship = requireScholarshipExists(scholarshipId, false);
        if (membershipRole(scholarshipId, actor) == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only designated review panel members can submit panel evaluations.");
        }
        if ("ARCHIVED".equals(scholarship.get("status"))) {
            throw bad("Archived scholarships cannot accept new panel evaluations.");
        }
        String status = Objects.toString(app.get("status"), "");
        if ("IN_PROCESS".equals(status)) {
            throw bad("Submit the scholarship application before recording a panel review.");
        }
        if (List.of("AWARDED", "NOT_SELECTED").contains(status)) {
            throw bad("Scholarship application already has a final selection.");
        }

        String recommendation = Objects.toString(input.get("recommendation"), "").trim();
        if (!PANEL_RECOMMENDATIONS.contains(recommendation)) {
            throw bad("Choose SELECT, ALTERNATE, or DO_NOT_SELECT.");
        }
        Integer score = parseOptionalScore(input.get("score"));
        String comments = Objects.toString(input.get("comments"), "").trim();
        if (comments.isEmpty() || comments.length() > 4000) {
            throw bad("Provide panel evaluation comments (maximum 4000 characters).");
        }

        db.update(
            "MERGE INTO scholarship_panel_reviews(scholarship_application_id,reviewer_id,recommendation,score,comments,updated_at) "
                + "KEY(scholarship_application_id,reviewer_id) VALUES(?,?,?,?,?,CURRENT_TIMESTAMP)",
            appId, actor.get("id"), recommendation, score, comments
        );
        return getPanelReviews(actor, appId);
    }

    @Transactional
    public Map<String, Object> finalSelection(Map<String, Object> actor, long scholarshipId, Map<String, Object> input) {
        if (!Set.of("selected_application_ids", "finalize_remaining", "decision_rationale").containsAll(input.keySet())) {
            throw bad("Unknown final selection field.");
        }
        var scholarship = requireScholarshipExists(scholarshipId, true);
        requireCanFinalizeSelection(scholarshipId, actor);
        if ("ARCHIVED".equals(scholarship.get("status"))) {
            throw bad("Archived scholarships cannot grant new awards.");
        }

        List<Long> selectedIds = parseSelectedIds(input.get("selected_application_ids"));
        if (selectedIds.isEmpty()) {
            throw bad("Select at least one submitted applicant to award the scholarship.");
        }
        boolean finalizeRemaining = !input.containsKey("finalize_remaining") || parseBooleanFlag(input.get("finalize_remaining"));
        String rationale = Objects.toString(input.get("decision_rationale"), "").trim();
        if (rationale.length() > 2000) {
            throw bad("Decision rationale exceeds 2000 characters.");
        }

        var appRows = db.queryForList("SELECT * FROM scholarship_applications WHERE scholarship_id=? FOR UPDATE", scholarshipId);
        var byId = new LinkedHashMap<Long, Map<String, Object>>();
        for (var row : appRows) {
            byId.put(((Number) row.get("id")).longValue(), row);
        }

        for (Long appId : selectedIds) {
            var row = byId.get(appId);
            if (row == null) throw bad("Application #" + appId + " does not belong to this scholarship.");
            if ("IN_PROCESS".equals(row.get("status"))) {
                throw bad("Application #" + appId + " must be submitted before final selection.");
            }
        }

        int maxAwards = ((Number) scholarship.get("max_awards")).intValue();
        int alreadyAwarded = 0;
        for (var row : appRows) {
            if ("AWARDED".equals(row.get("status"))) {
                long appId = ((Number) row.get("id")).longValue();
                boolean staysAwarded = !finalizeRemaining || selectedIds.contains(appId);
                if (!staysAwarded && "DISBURSED".equals(row.get("disbursement_status"))) {
                    throw bad("Cannot unselect application #" + appId + " after funds have already been disbursed.");
                }
                if (staysAwarded) {
                    alreadyAwarded++;
                }
            }
        }
        long newlySelected = selectedIds.stream()
            .filter(appId -> !"AWARDED".equals(byId.get(appId).get("status")))
            .count();
        if (alreadyAwarded + newlySelected > maxAwards) {
            throw bad("Selected recipients exceed this scholarship's maximum awards (" + maxAwards + ").");
        }

        Timestamp now = Timestamp.from(Instant.now());
        long actorId = ((Number) actor.get("id")).longValue();
        var selectedSet = new LinkedHashSet<>(selectedIds);
        for (Long appId : selectedIds) {
            db.update(
                "UPDATE scholarship_applications SET status='AWARDED',decided_by=?,decided_at=?,decision_rationale=?,"
                    + "disbursement_status=CASE WHEN disbursement_status IS NULL OR disbursement_status='' THEN 'PENDING_DISBURSEMENT' ELSE disbursement_status END,"
                    + "updated_at=? WHERE id=?",
                actorId, now, rationale, now, appId
            );
        }

        int notSelectedCount = 0;
        if (finalizeRemaining) {
            for (var row : appRows) {
                long appId = ((Number) row.get("id")).longValue();
                String status = Objects.toString(row.get("status"), "");
                if (!selectedSet.contains(appId) && !"IN_PROCESS".equals(status)) {
                    db.update(
                        "UPDATE scholarship_applications SET status='NOT_SELECTED',decided_by=?,decided_at=?,decision_rationale=?,"
                            + "disbursement_status='PENDING_DISBURSEMENT',disbursement_reference='',disbursement_notes='',disbursed_at=NULL,"
                            + "updated_at=? WHERE id=?",
                        actorId, now, rationale, now, appId
                    );
                    notSelectedCount++;
                }
            }
        }

        Integer updatedAwardedCount = db.queryForObject(
            "SELECT COUNT(*) FROM scholarship_applications WHERE scholarship_id=? AND status='AWARDED'",
            Integer.class,
            scholarshipId
        );
        int awardedCount = updatedAwardedCount == null ? 0 : updatedAwardedCount;
        db.update("UPDATE scholarships SET awarded_count=?,updated_at=? WHERE id=?", awardedCount, now, scholarshipId);

        var response = new LinkedHashMap<String, Object>();
        response.put("scholarship_id", scholarshipId);
        response.put("awarded_count", awardedCount);
        response.put("max_awards", maxAwards);
        response.put("selected_application_ids", selectedIds);
        response.put("not_selected_count", notSelectedCount);
        response.put("decided_by", actorId);
        response.put("decided_by_username", actor.get("username"));
        response.put("decided_at", now.toInstant().toString());
        return response;
    }

    private Map<String, Object> requireScholarshipExists(long scholarshipId, boolean forUpdate) {
        var rows = db.queryForList(
            "SELECT * FROM scholarships WHERE id=?" + (forUpdate ? " FOR UPDATE" : ""),
            scholarshipId
        );
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    private Map<String, Object> loadApplication(long appId, boolean forUpdate) {
        var rows = db.queryForList(
            "SELECT * FROM scholarship_applications WHERE id=?" + (forUpdate ? " FOR UPDATE" : ""),
            appId
        );
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    private static Map<String, Object> summarizeReviews(int panelSize, List<Map<String, Object>> reviews) {
        int selectVotes = 0;
        int alternateVotes = 0;
        int doNotSelectVotes = 0;
        long scoreSum = 0;
        int scoredCount = 0;
        for (var review : reviews) {
            String rec = Objects.toString(review.get("recommendation"), "");
            switch (rec) {
                case "SELECT" -> selectVotes++;
                case "ALTERNATE" -> alternateVotes++;
                case "DO_NOT_SELECT" -> doNotSelectVotes++;
                default -> {
                }
            }
            Object s = review.get("score");
            if (s instanceof Number n) {
                scoreSum += n.longValue();
                scoredCount++;
            }
        }
        var summary = new LinkedHashMap<String, Object>();
        summary.put("panel_size", panelSize);
        summary.put("submitted_reviews", reviews.size());
        summary.put("select_votes", selectVotes);
        summary.put("alternate_votes", alternateVotes);
        summary.put("do_not_select_votes", doNotSelectVotes);
        summary.put("average_score", scoredCount == 0 ? null : Math.round((scoreSum * 10.0) / scoredCount) / 10.0);
        return summary;
    }

    private static long parseLongId(Object raw, String field) {
        String text = Objects.toString(raw, "").trim();
        if (text.isEmpty()) throw bad("Provide a valid " + field + ".");
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw bad("Provide a valid numeric " + field + ".");
        }
    }

    private static Integer parseOptionalScore(Object raw) {
        if (raw == null) return null;
        String text = raw.toString().trim();
        if (text.isEmpty()) return null;
        try {
            int score = Integer.parseInt(text);
            if (score < 1 || score > 100) throw new NumberFormatException();
            return score;
        } catch (NumberFormatException e) {
            throw bad("Panel review score must be an integer between 1 and 100.");
        }
    }

    private static List<Long> parseSelectedIds(Object raw) {
        if (raw == null) return List.of();
        var ids = new LinkedHashSet<Long>();
        if (raw instanceof Collection<?> list) {
            for (Object item : list) {
                long id = parseLongId(item, "selected_application_ids");
                if (!ids.add(id)) throw bad("Duplicate application ID in selected_application_ids.");
            }
            return new ArrayList<>(ids);
        }
        String text = raw.toString().trim();
        if (text.isEmpty()) return List.of();
        for (String token : text.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                long id = parseLongId(trimmed, "selected_application_ids");
                if (!ids.add(id)) throw bad("Duplicate application ID in selected_application_ids.");
            }
        }
        return new ArrayList<>(ids);
    }

    private static boolean parseBooleanFlag(Object raw) {
        if (raw instanceof Boolean b) return b;
        String text = Objects.toString(raw, "").trim().toLowerCase(Locale.ROOT);
        if ("true".equals(text)) return true;
        if ("false".equals(text)) return false;
        throw bad("finalize_remaining must be true or false.");
    }
}
