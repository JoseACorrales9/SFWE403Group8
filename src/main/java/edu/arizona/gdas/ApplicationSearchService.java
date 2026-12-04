package edu.arizona.gdas;

import java.util.*;
import java.math.BigDecimal;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static edu.arizona.gdas.AdmissionsService.bad;

@Service
public class ApplicationSearchService {
    public static final List<String> REPORT_FIELDS = List.of("id", "applicant_name", "program_name", "program_id",
            "campus", "term", "status", "decision", "department_decision", "intent", "submitted_at", "updated_at",
            "full_name", "pronoun", "mailing_address", "email", "phone", "date_of_birth", "citizenship",
            "country_of_birth", "residence", "visa", "military", "ua_affiliation", "prior_ua", "tuition", "ethnicity",
            "gender", "education", "payment", "documents", "reference_contacts", "statement", "has_sponsor",
            "sponsor_name", "sponsor_contact", "has_ta_ra", "ta_ra_details", "requires_funding",
            "tuition_scholarship_sufficient", "international", "english_test_date", "english_score", "answers",
            "details");
    private static final Set<String> CONTROLS = Set.of("report_type", "columns", "limit", "offset", "group_by");
    private static final Map<String, String> ALIASES = Map.of("program", "program_name", "applicant", "applicant_name",
            "legal_residence_country", "residence");
    private final JdbcTemplate db;
    private final AccessControl access;
    private final ObjectMapper json;

    public ApplicationSearchService(JdbcTemplate db, AccessControl access, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.json = json;
    }

    private static Map<String, Object> lowercaseKeys(Map<String, Object> source) {
        Map<String, Object> normalized = new LinkedHashMap<>();

        for (var entry : source.entrySet()) {
            normalized.put(
                    entry.getKey().toLowerCase(Locale.ROOT),
                    entry.getValue());
        }

        return normalized;
    }

    public void validateField(String field) {
        if (REPORT_FIELDS.contains(field))
            return;
        // Arbitrary submitted/supplemental fields use an explicit JSON namespace. No
        // SQL is built from paths.
        if (field.matches(
                "(?:details|answers|education|payment|documents|reference_contacts)\\.[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*"))
            return;
        throw bad("Unknown application field: " + field);
    }

    private void validate(Map<String, String> filters) {
        if (filters.size() > 90)
            throw bad("Too many filters.");
        for (var e : filters.entrySet()) {
            if (CONTROLS.contains(e.getKey()))
                continue;
            String key = e.getKey().replaceFirst("__(eq|contains|gte|lte|exists)$", "");
            validateField(ALIASES.getOrDefault(key, key));
            if (e.getValue().length() > 4000)
                throw bad("Filter is too long.");
        }
    }

    public List<Map<String, Object>> search(Map<String, Object> actor, Map<String, String> filters) {
        return search(actor, filters, row -> true);
    }

    public List<Map<String, Object>> search(
            Map<String, Object> actor,
            Map<String, String> filters,
            java.util.function.Predicate<Map<String, Object>> extraFilter) {
        validate(filters);
        var authorized = access.applications(actor);
        // Batch context and child metadata reads instead of a query for every
        // application.
        Map<Long, Map<String, Object>> context = new HashMap<>();
        for (var c : db.queryForList(
                "SELECT a.id,p.name AS program_name,p.level AS degree_level,u.first_name,u.last_name,u.email,u.phone FROM applications a JOIN programs p ON p.id=a.program_id JOIN accounts u ON u.id=a.account_id WHERE "
                        + access.scope(actor),
                access.scopeArgs(actor)))
            context.put(((Number) c.get("id")).longValue(), lowercaseKeys(c));
        Map<Long, Object> payments = new HashMap<>();
        for (var p : db.queryForList(
                "SELECT x.application_id,x.amount,x.currency,x.status,x.reference,x.created_at FROM application_payments x JOIN applications a ON a.id=x.application_id WHERE "
                        + access.scope(actor),
                access.scopeArgs(actor)))
            payments.put(((Number) p.get("application_id")).longValue(), lowercaseKeys(p));
        Map<Long, List<Map<String, Object>>> documents = new HashMap<>();
        for (var d : db.queryForList(
                "SELECT x.id,x.application_id,x.document_type,x.file_name,x.file_size,x.created_at FROM application_documents x JOIN applications a ON a.id=x.application_id WHERE "
                        + access.scope(actor),
                access.scopeArgs(actor)))

            documents.computeIfAbsent(
                    ((Number) d.get("application_id")).longValue(),
                    ignored -> new ArrayList<>()).add(lowercaseKeys(d));

        var result = new ArrayList<Map<String, Object>>();
        for (var a : authorized) {
            long id = ((Number) a.get("id")).longValue();
            var c = context.get(id);
            var f = details(a.get("details"));
            var row = new LinkedHashMap<String, Object>(f);
            row.putAll(lowercaseKeys(a));
            row.put("details", f);
            row.put("program_name", c.get("program_name"));
            row.put("degree_level", c.get("degree_level"));
            row.put("applicant_name",
                    Objects.toString(f.getOrDefault("full_name", c.get("first_name") + " " + c.get("last_name")), ""));
            row.put("email", f.getOrDefault("email", c.get("email")));
            row.put("phone", f.getOrDefault("phone", c.get("phone")));
            row.put("residence", f.getOrDefault("residence", f.getOrDefault("legal_residence_country", "")));
            row.put("gender", f.getOrDefault("gender", ""));
            row.put("payment", payments.get(id));
            row.put("documents", documents.getOrDefault(id, List.of()));
            if (!List.of("ADMIN", "ADVISOR", "REVIEWER").contains(actor.get("role")))
                row.remove("department_decision");
            if (matches(row, filters) && extraFilter.test(row))
                result.add(row);
        }
        return paginate(result, filters);
    }

    public List<Map<String, Object>> paginate(List<Map<String, Object>> rows, Map<String, String> filters) {
        int offset = integer(filters.getOrDefault("offset", "0"), 0, Integer.MAX_VALUE);
        int limit = integer(filters.getOrDefault("limit", "1000000"), 1, 1000000);
        return new ArrayList<>(rows.subList(Math.min(offset, rows.size()),
                Math.min(rows.size(), (int) Math.min((long) offset + limit, Integer.MAX_VALUE))));
    }

    private int integer(String value, int min, int max) {
        try {
            int n = Integer.parseInt(value);
            if (n < min || n > max)
                throw new NumberFormatException();
            return n;
        } catch (NumberFormatException e) {
            throw bad("Invalid paging value.");
        }
    }

    private Map<String, Object> details(Object raw) {
        try {
            return json.readValue(Objects.toString(raw, "{}"), new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception e) {
            throw new IllegalStateException("Invalid stored application JSON", e);
        }
    }

    public Object field(Map<String, Object> row, String path) {
        return walk(row, path.split("\\."), 0);
    }

    private Object walk(Object value, String[] keys, int index) {
        if (index == keys.length)
            return value;
        if (value instanceof List<?> list) {
            if (keys[index].matches("[0-9]+")) {
                try {
                    int n = Integer.parseInt(keys[index]);
                    return n < list.size() ? walk(list.get(n), keys, index + 1) : null;
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            return list.stream().map(v -> walk(v, keys, index)).filter(Objects::nonNull).toList();
        }
        if (value instanceof Map<?, ?> map)
            return walk(map.get(keys[index]), keys, index + 1);
        return null;
    }

    private boolean matches(Map<String, Object> row, Map<String, String> filters) {
        for (var e : filters.entrySet()) {
            if (CONTROLS.contains(e.getKey()) || e.getValue().isBlank())
                continue;
            String key = e.getKey(), op = "contains";
            int split = key.lastIndexOf("__");
            if (split >= 0) {
                op = key.substring(split + 2);
                key = key.substring(0, split);
            }
            key = ALIASES.getOrDefault(key, key);
            String expected = e.getValue().trim();
            if (key.equals("decision") && expected.equalsIgnoreCase("INTENT_TO_MATRICULATE")) {
                if (!Boolean.TRUE.equals(row.get("intent")))
                    return false;
                continue;
            }
            if (key.equals("decision") && expected.equalsIgnoreCase("RECOMMEND")) {
                if (!"RECOMMEND".equals(row.get("department_decision")))
                    return false;
                continue;
            }
            if (key.equals("status") && Set.of("PENDING", "IN PROGRESS").contains(expected.toUpperCase(Locale.ROOT)))
                expected = "IN_PROCESS";
            if (Set.of("gender", "status", "decision", "campus", "intent", "department_decision", "program_id")
                    .contains(key) && split < 0)
                op = "eq";
            if (!matchValue(field(row, key), expected, op))
                return false;
        }
        return true;
    }

    private boolean matchValue(Object candidate, String expected, String op) {
        if (op.equals("exists"))
            return Boolean.parseBoolean(expected) == (candidate != null && !candidate.toString().isBlank());
        if (candidate instanceof Collection<?> list) {
            for (var item : list)
                if (matchValue(item, expected, op))
                    return true;
            return false;
        }
        String text = Objects.toString(candidate, "");
        if (op.equals("gte") || op.equals("lte")) {
            BigDecimal filter;
            try {
                filter = new BigDecimal(expected);
            } catch (NumberFormatException e) {
                throw bad("Provide a numeric comparison value.");
            }
            if (text.isBlank())
                return false;
            try {
                int compared = new BigDecimal(text).compareTo(filter);
                return op.equals("gte") ? compared >= 0 : compared <= 0;
            } catch (NumberFormatException e) {
                throw bad("Numeric comparisons require numeric field values and a numeric filter.");
            }
        }
        if (op.equals("eq"))
            return text.equalsIgnoreCase(expected);
        return text.toLowerCase(Locale.ROOT).contains(expected.toLowerCase(Locale.ROOT));
    }

    public String csvValue(Object value) {
        if (value instanceof Map<?, ?> || value instanceof Collection<?>)
            try {
                return json.writeValueAsString(value);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        return Objects.toString(value, "");
    }

    public Map<String, Object> analytics(Map<String, Object> actor, Map<String, String> filters) {
        access.requireRole(actor, "ADMIN", "ADVISOR");
        var rows = search(actor, filters);
        var groups = new LinkedHashMap<String, Map<String, Long>>();
        for (String name : List.of("program_name", "degree_level", "ethnicity", "residence", "gender", "campus",
                "prior_degree", "prior_ua_degree", "term", "status", "decision", "department_decision", "intent"))
            groups.put(name, new TreeMap<>());
        for (var row : rows) {
            for (String name : groups.keySet()) {
                var values = new LinkedHashSet<String>();
                if (name.equals("prior_degree")) {
                    Object education = row.get("education");
                    if (education instanceof List<?> list)
                        for (Object record : list)
                            if (record instanceof Map<?, ?> m)
                                values.add(Objects.toString(m.get("degree_type"), "Unknown"));
                            else {
                            }
                    if (values.isEmpty())
                        values.add(Objects.toString(field(row, "details.degree_type"), "Unknown"));
                } else if (name.equals("prior_ua_degree")) {
                    Object education = row.get("education");
                    boolean ua = false;
                    if (education instanceof List<?> list) {
                        for (var record : list)
                            if (record instanceof Map<?, ?> m && Objects.toString(m.get("university"), "")
                                    .equalsIgnoreCase("University of Arizona"))
                                ua = true;
                    } else
                        ua = "University of Arizona"
                                .equalsIgnoreCase(Objects.toString(field(row, "details.university"), ""));
                    values.add(ua ? "Yes" : "No");
                } else {
                    String value = Objects.toString(row.get(name), "Unknown");
                    values.add(value.isBlank() ? "Unknown" : value);
                }
                for (String value : values)
                    groups.get(name).merge(value, 1L, Long::sum);
            }
        }
        return Map.of("total", rows.size(), "groups", groups, "note",
                "Prior-degree counts count each distinct degree type once per application; one application may appear in multiple degree categories.");
    }
}
