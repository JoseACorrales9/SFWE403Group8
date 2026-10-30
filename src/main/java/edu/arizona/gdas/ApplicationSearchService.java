package edu.arizona.gdas;

import java.util.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ApplicationSearchService {
    private final JdbcTemplate db;
    private final AccessControl access;
    private final ObjectMapper json;

    public ApplicationSearchService(JdbcTemplate db, AccessControl access, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.json = json;
    }

    public List<Map<String, Object>> search(Map<String, Object> actor, Map<String, String> filters) {
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Map<String, Object> application : access.applications(actor)) {
            long id = ((Number) application.get("id")).longValue();
            Map<String, Object> context = db.queryForMap(
                "SELECT p.name AS program_name,p.campus,p.term,a.first_name,a.last_name "
                    + "FROM applications x JOIN programs p ON p.id=x.program_id "
                    + "JOIN accounts a ON a.id=x.account_id WHERE x.id=?", id);
            Map<String, Object> details = details(application.get("details"));
            String applicantName = value(details.get("full_name"));
            if (applicantName.isBlank()) {
                applicantName = (value(context.get("first_name")) + " " + value(context.get("last_name"))).trim();
            }

            Map<String, Object> result = new LinkedHashMap<>(application);
            result.remove("details");
            result.put("program_name", context.get("program_name"));
            result.put("campus", context.get("campus"));
            result.put("term", context.get("term"));
            result.put("applicant_name", applicantName);
            result.put("gender", value(details.get("gender")));
            result.put("residence", firstValue(details, "residence", "legal_residence_country"));

            if (matches(result, filters)) matches.add(result);
        }
        return matches;
    }

    private Map<String, Object> details(Object raw) {
        if (!(raw instanceof String text) || text.isBlank()) return Map.of();
        try {
            return json.readValue(text, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private boolean matches(Map<String, Object> row, Map<String, String> filters) {
        return contains(row.get("program_name"), filters.get("program"))
            && contains(row.get("applicant_name"), filters.get("applicant"))
            && exact(row.get("gender"), filters.get("gender"))
            && contains(row.get("residence"), filters.get("residence"))
            && exact(row.get("campus"), filters.get("campus"))
            && contains(row.get("term"), filters.get("term"))
            && exact(row.get("status"), filters.get("status"))
            && exact(row.get("decision"), filters.get("decision"));
    }

    private static boolean contains(Object candidate, String filter) {
        return filter == null || filter.isBlank()
            || value(candidate).toLowerCase(Locale.ROOT).contains(filter.trim().toLowerCase(Locale.ROOT));
    }

    private static boolean exact(Object candidate, String filter) {
        return filter == null || filter.isBlank()
            || value(candidate).equalsIgnoreCase(filter.trim());
    }

    private static String firstValue(Map<String, Object> details, String first, String second) {
        String value = value(details.get(first));
        return value.isBlank() ? value(details.get(second)) : value;
    }

    private static String value(Object value) {
        return Objects.toString(value, "").trim();
    }
}
