package edu.arizona.gdas;

import java.util.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ApplicationSearchService {
    private static final String PROGRAM_NAME = "program_name";
    private static final String CAMPUS = "campus";
    private static final String RESIDENCE = "residence";
    private static final String GENDER = "gender";
    private static final String STATUS = "status";
    private static final String DECISION = "decision";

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
                "SELECT p.name AS program_name,p.campus,p.term,a.first_name,a.last_name,a.email "
                    + "FROM applications x JOIN programs p ON p.id=x.program_id "
                    + "JOIN accounts a ON a.id=x.account_id WHERE x.id=?", id);
            Map<String, Object> details = details(application.get("details"));
            String applicantName = value(details.get("full_name"));
            if (applicantName.isBlank()) {
                applicantName = (value(context.get("first_name")) + " " + value(context.get("last_name"))).trim();
            }

            Map<String, Object> result = new LinkedHashMap<>(application);
            result.remove("details");
            result.put(PROGRAM_NAME, context.get(PROGRAM_NAME));
            result.put(CAMPUS, context.get(CAMPUS));
            result.put("email", context.get("email"));
            result.put("term", context.get("term"));
            result.put("applicant_name", applicantName);
            result.put(GENDER, value(details.get(GENDER)));
            result.put(RESIDENCE, firstValue(details, RESIDENCE, "legal_residence_country"));

            if (matches(result, filters)) matches.add(result);
        }
        return matches;
    }

    private Map<String, Object> details(Object raw) {
        if (!(raw instanceof String text) || text.isBlank()) return Map.of();
        try {
            return json.readValue(text, new TypeReference<Map<String, Object>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored application details are not valid JSON.", e);
        }
    }

    private boolean matches(Map<String, Object> row, Map<String, String> filters) {
        return contains(row.get(PROGRAM_NAME), filters.get("program"))
            && contains(row.get("applicant_name"), filters.get("applicant"))
            && exact(row.get(GENDER), filters.get(GENDER))
            && contains(row.get(RESIDENCE), filters.get(RESIDENCE))
            && exact(row.get(CAMPUS), filters.get(CAMPUS))
            && contains(row.get("term"), filters.get("term"))
            && exact(row.get(STATUS), filters.get(STATUS))
            && exact(row.get(DECISION), filters.get(DECISION));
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
