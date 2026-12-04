package edu.arizona.gdas;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.bad;

/** Generates fund disbursement reports and tracks disbursement readiness for awarded scholarship recipients (8.6.1). */
@Service
public class ScholarshipDisbursementService {
    public static final Set<String> DISBURSEMENT_STATUSES = Set.of(
        "PENDING_DISBURSEMENT", "AUTHORIZED", "DISBURSED", "ON_HOLD"
    );
    private static final Set<String> REPORT_FILTERS = Set.of(
        "scholarship_id", "award_year", "college", "frequency", "disbursement_status"
    );
    private static final List<String> CSV_COLUMNS = List.of(
        "application_id", "scholarship_id", "scholarship_name", "award_year", "college",
        "recipient_name", "recipient_email", "username", "net_id", "net_id_present",
        "major", "gpa", "requires_funding", "award_amount", "frequency",
        "installment_guidance", "disbursement_requirements", "contact_name", "contact_info",
        "decided_at", "decided_by_username", "decision_rationale",
        "disbursement_status", "disbursement_reference", "disbursement_notes", "disbursed_at"
    );

    private final JdbcTemplate db;
    private final AccessControl access;
    private final ObjectMapper json;

    public ScholarshipDisbursementService(JdbcTemplate db, AccessControl access, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.json = json;
    }

    public Map<String, Object> reportForScholarship(Map<String, Object> actor, long scholarshipId, Map<String, String> filters) {
        var merged = new LinkedHashMap<>(filters == null ? Map.of() : filters);
        merged.put("scholarship_id", String.valueOf(scholarshipId));
        return report(actor, merged);
    }

    public String reportCsvForScholarship(Map<String, Object> actor, long scholarshipId, Map<String, String> filters) {
        var merged = new LinkedHashMap<>(filters == null ? Map.of() : filters);
        merged.put("scholarship_id", String.valueOf(scholarshipId));
        return reportCsv(actor, merged);
    }

    public Map<String, Object> report(Map<String, Object> actor, Map<String, String> filters) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        if (!REPORT_FILTERS.containsAll(filters.keySet())) {
            throw bad("Unknown disbursement report filter.");
        }

        Long scholarshipId = parseOptionalId(filters.get("scholarship_id"), "scholarship_id");
        if (scholarshipId != null) {
            var existing = db.queryForList("SELECT id,awarded_count FROM scholarships WHERE id=?", scholarshipId);
            if (existing.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            int awarded = ((Number) existing.get(0).get("awarded_count")).intValue();
            if (awarded <= 0) {
                throw bad("Select at least one scholarship recipient before generating a disbursement report.");
            }
        }

        Integer awardYear = parseOptionalInt(filters.get("award_year"), 2000, 2100, "award_year");
        String college = Objects.toString(filters.get("college"), "").trim().toLowerCase(Locale.ROOT);
        String frequency = Objects.toString(filters.get("frequency"), "").trim();
        if (!frequency.isEmpty() && !ScholarshipService.FREQUENCIES.contains(frequency)) {
            throw bad("Invalid scholarship frequency.");
        }
        String disbursementStatus = Objects.toString(filters.get("disbursement_status"), "").trim();
        if (!disbursementStatus.isEmpty() && !DISBURSEMENT_STATUSES.contains(disbursementStatus)) {
            throw bad("Invalid disbursement status.");
        }

        var sql = new StringBuilder(
            "SELECT sa.id AS application_id,sa.scholarship_id,sa.account_id AS recipient_account_id,sa.details,"
                + "sa.decided_at,sa.decision_rationale,sa.disbursement_status,sa.disbursement_reference,"
                + "sa.disbursement_notes,sa.disbursed_at,"
                + "s.name AS scholarship_name,s.college,s.award_year,s.amount AS award_amount,"
                + "s.frequency,s.disbursement_requirements,s.contact_name,s.contact_info,"
                + "u.username,u.first_name,u.last_name,u.email AS account_email,u.phone AS account_phone,u.net_id,"
                + "d.username AS decided_by_username "
                + "FROM scholarship_applications sa "
                + "JOIN scholarships s ON s.id=sa.scholarship_id "
                + "JOIN accounts u ON u.id=sa.account_id "
                + "LEFT JOIN accounts d ON d.id=sa.decided_by "
                + "WHERE sa.status='AWARDED'"
        );
        var args = new ArrayList<Object>();
        if (scholarshipId != null) {
            sql.append(" AND sa.scholarship_id=?");
            args.add(scholarshipId);
        }
        if (awardYear != null) {
            sql.append(" AND s.award_year=?");
            args.add(awardYear);
        }
        if (!frequency.isEmpty()) {
            sql.append(" AND s.frequency=?");
            args.add(frequency);
        }
        if (!disbursementStatus.isEmpty()) {
            sql.append(" AND COALESCE(NULLIF(sa.disbursement_status,''),'PENDING_DISBURSEMENT')=?");
            args.add(disbursementStatus);
        }
        sql.append(" ORDER BY s.award_year DESC, LOWER(s.name), sa.id ASC");

        var rawRows = db.queryForList(sql.toString(), args.toArray());
        var recipients = new ArrayList<Map<String, Object>>();
        var byScholarship = new LinkedHashMap<Long, Map<String, Object>>();

        BigDecimal totalCommitted = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal pendingAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal authorizedAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal disbursedAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal onHoldAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int pendingCount = 0;
        int authorizedCount = 0;
        int disbursedCount = 0;
        int onHoldCount = 0;
        int missingNetIdCount = 0;

        for (var raw : rawRows) {
            String rowCollege = Objects.toString(raw.get("college"), "");
            if (!college.isEmpty() && !rowCollege.toLowerCase(Locale.ROOT).contains(college)) {
                continue;
            }
            var details = decodeDetails(raw.get("details"));
            String netId = Objects.toString(raw.get("net_id"), "").trim();
            boolean netIdPresent = !netId.isEmpty();
            if (!netIdPresent) missingNetIdCount++;

            String fallbackName = (Objects.toString(raw.get("first_name"), "") + " " + Objects.toString(raw.get("last_name"), "")).trim();
            String recipientName = Objects.toString(details.get("full_name"), fallbackName);
            String recipientEmail = Objects.toString(details.get("email"), Objects.toString(raw.get("account_email"), ""));
            BigDecimal awardAmount = ((BigDecimal) raw.get("award_amount")).setScale(2, RoundingMode.HALF_UP);
            String rowFreq = Objects.toString(raw.get("frequency"), "ANNUAL");
            String status = Objects.toString(raw.get("disbursement_status"), "").trim();
            if (status.isEmpty()) status = "PENDING_DISBURSEMENT";

            totalCommitted = totalCommitted.add(awardAmount);
            switch (status) {
                case "AUTHORIZED" -> {
                    authorizedCount++;
                    authorizedAmount = authorizedAmount.add(awardAmount);
                }
                case "DISBURSED" -> {
                    disbursedCount++;
                    disbursedAmount = disbursedAmount.add(awardAmount);
                }
                case "ON_HOLD" -> {
                    onHoldCount++;
                    onHoldAmount = onHoldAmount.add(awardAmount);
                }
                default -> {
                    pendingCount++;
                    pendingAmount = pendingAmount.add(awardAmount);
                }
            }

            var item = new LinkedHashMap<String, Object>();
            item.put("application_id", raw.get("application_id"));
            item.put("scholarship_id", raw.get("scholarship_id"));
            item.put("scholarship_name", raw.get("scholarship_name"));
            item.put("award_year", raw.get("award_year"));
            item.put("college", rowCollege);
            item.put("recipient_account_id", raw.get("recipient_account_id"));
            item.put("username", raw.get("username"));
            item.put("net_id", netId);
            item.put("net_id_present", netIdPresent);
            item.put("recipient_name", recipientName);
            item.put("recipient_email", recipientEmail);
            item.put("recipient_phone", Objects.toString(raw.get("account_phone"), ""));
            item.put("major", Objects.toString(details.get("major"), ""));
            item.put("gpa", details.get("gpa"));
            item.put("requires_funding", details.get("requires_funding"));
            item.put("award_amount", awardAmount);
            item.put("frequency", rowFreq);
            item.put("installment_guidance", installmentGuidance(rowFreq, awardAmount));
            item.put("disbursement_requirements", raw.get("disbursement_requirements"));
            item.put("contact_name", raw.get("contact_name"));
            item.put("contact_info", raw.get("contact_info"));
            item.put("decided_at", raw.get("decided_at"));
            item.put("decided_by_username", Objects.toString(raw.get("decided_by_username"), ""));
            item.put("decision_rationale", Objects.toString(raw.get("decision_rationale"), ""));
            item.put("disbursement_status", status);
            item.put("disbursement_reference", Objects.toString(raw.get("disbursement_reference"), ""));
            item.put("disbursement_notes", Objects.toString(raw.get("disbursement_notes"), ""));
            item.put("disbursed_at", raw.get("disbursed_at"));
            recipients.add(item);

            long sid = ((Number) raw.get("scholarship_id")).longValue();
            var group = byScholarship.computeIfAbsent(sid, ignored -> {
                var g = new LinkedHashMap<String, Object>();
                g.put("scholarship_id", sid);
                g.put("scholarship_name", raw.get("scholarship_name"));
                g.put("award_year", raw.get("award_year"));
                g.put("college", rowCollege);
                g.put("frequency", rowFreq);
                g.put("per_award_amount", awardAmount);
                g.put("recipient_count", 0);
                g.put("total_award_amount", BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                g.put("disbursement_requirements", raw.get("disbursement_requirements"));
                g.put("contact_name", raw.get("contact_name"));
                g.put("contact_info", raw.get("contact_info"));
                return g;
            });
            group.put("recipient_count", ((Number) group.get("recipient_count")).intValue() + 1);
            group.put("total_award_amount", ((BigDecimal) group.get("total_award_amount")).add(awardAmount));
        }

        var summary = new LinkedHashMap<String, Object>();
        summary.put("total_recipients", recipients.size());
        summary.put("total_committed_amount", totalCommitted);
        summary.put("pending_disbursement_count", pendingCount);
        summary.put("pending_disbursement_amount", pendingAmount);
        summary.put("authorized_count", authorizedCount);
        summary.put("authorized_amount", authorizedAmount);
        summary.put("disbursed_count", disbursedCount);
        summary.put("disbursed_amount", disbursedAmount);
        summary.put("on_hold_count", onHoldCount);
        summary.put("on_hold_amount", onHoldAmount);
        summary.put("missing_net_id_count", missingNetIdCount);

        var report = new LinkedHashMap<String, Object>();
        report.put("generated_at", Instant.now().toString());
        report.put("summary", summary);
        report.put("by_scholarship", new ArrayList<>(byScholarship.values()));
        report.put("recipients", recipients);
        return report;
    }

    @SuppressWarnings("unchecked")
    public String reportCsv(Map<String, Object> actor, Map<String, String> filters) {
        var report = report(actor, filters);
        var recipients = (List<Map<String, Object>>) report.get("recipients");
        var csv = new StringBuilder(String.join(",", CSV_COLUMNS)).append("\r\n");
        for (var row : recipients) {
            for (int i = 0; i < CSV_COLUMNS.size(); i++) {
                if (i > 0) csv.append(',');
                csv.append(csvCell(row.get(CSV_COLUMNS.get(i))));
            }
            csv.append("\r\n");
        }
        return csv.toString();
    }

    @Transactional
    public Map<String, Object> updateDisbursement(Map<String, Object> actor, long appId, Map<String, String> input) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        if (!Set.of("disbursement_status", "disbursement_reference", "disbursement_notes").containsAll(input.keySet())) {
            throw bad("Unknown disbursement field.");
        }
        var rows = db.queryForList("SELECT * FROM scholarship_applications WHERE id=? FOR UPDATE", appId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var app = rows.get(0);
        if (!"AWARDED".equals(app.get("status"))) {
            throw bad("Disbursement status can only be recorded for awarded scholarship recipients.");
        }

        String status = AdmissionsService.required(input, "disbursement_status", 30);
        if (!DISBURSEMENT_STATUSES.contains(status)) {
            throw bad("Choose PENDING_DISBURSEMENT, AUTHORIZED, DISBURSED, or ON_HOLD.");
        }
        String reference = Objects.toString(input.get("disbursement_reference"), "").trim();
        if (reference.length() > 100) throw bad("Disbursement reference exceeds 100 characters.");
        String notes = Objects.toString(input.get("disbursement_notes"), "").trim();
        if (notes.length() > 1000) throw bad("Disbursement notes exceed 1000 characters.");

        if ("DISBURSED".equals(status)) {
            db.update(
                "UPDATE scholarship_applications SET disbursement_status=?,disbursement_reference=?,disbursement_notes=?,"
                    + "disbursed_at=COALESCE(disbursed_at,CURRENT_TIMESTAMP),updated_at=CURRENT_TIMESTAMP WHERE id=?",
                status, reference, notes, appId
            );
        } else {
            db.update(
                "UPDATE scholarship_applications SET disbursement_status=?,disbursement_reference=?,disbursement_notes=?,"
                    + "disbursed_at=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=?",
                status, reference, notes, appId
            );
        }

        var updated = db.queryForMap(
            "SELECT id,scholarship_id,status,disbursement_status,disbursement_reference,disbursement_notes,disbursed_at "
                + "FROM scholarship_applications WHERE id=?",
            appId
        );
        return updated;
    }

    static String installmentGuidance(String frequency, BigDecimal awardAmount) {
        BigDecimal scaled = awardAmount.setScale(2, RoundingMode.HALF_UP);
        return switch (frequency) {
            case "ONE_TIME" -> "Single lump-sum disbursement of $" + scaled;
            case "SEMESTER" -> "Per-semester disbursement of $" + scaled;
            case "MULTI_YEAR" -> "Multi-year recurring award of $" + scaled + " per year (follow disbursement requirements)";
            default -> {
                BigDecimal half = scaled.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                yield "Annual award of $" + scaled + " (equal-half reference: $" + half + "/semester; follow disbursement requirements)";
            }
        };
    }

    private Map<String, Object> decodeDetails(Object raw) {
        try {
            return json.readValue(Objects.toString(raw, "{}"), new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static Long parseOptionalId(String raw, String field) {
        if (raw == null || raw.isBlank()) return null;
        try {
            long id = Long.parseLong(raw.trim());
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException e) {
            throw bad(field + " must be a positive integer.");
        }
    }

    private static Integer parseOptionalInt(String raw, int min, int max, String field) {
        if (raw == null || raw.isBlank()) return null;
        try {
            int n = Integer.parseInt(raw.trim());
            if (n < min || n > max) throw new NumberFormatException();
            return n;
        } catch (NumberFormatException e) {
            throw bad(field + " must be an integer between " + min + " and " + max + ".");
        }
    }

    private static String csvCell(Object value) {
        String text = Objects.toString(value, "");
        if (text.stripLeading().matches("(?s)^[=+@-].*")) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
