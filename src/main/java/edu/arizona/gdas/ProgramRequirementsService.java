package edu.arizona.gdas;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static edu.arizona.gdas.AdmissionsService.bad;

/**
 * Separate, additive contract so legacy program forms cannot erase structured
 * requirements.
 */
@Service
public class ProgramRequirementsService {
    public static final Set<String> DOCUMENT_TYPES = Set.of("TRANSCRIPT", "RESUME", "ESSAY", "ENGLISH_TEST");
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final AccessControl access;

    public ProgramRequirementsService(JdbcTemplate db, ObjectMapper json, AccessControl access) {
        this.db = db;
        this.json = json;
        this.access = access;
    }

    public Map<String, Object> read(long programId) {
        var databaseRow = db.queryForMap(
                "SELECT id,tuition_resident,tuition_nonresident,other_requirements,question_definitions,required_documents FROM programs WHERE id=?",
                programId);

        Map<String, Object> row = new LinkedHashMap<>();

        for (var entry : databaseRow.entrySet()) {
            row.put(
                    entry.getKey().toLowerCase(java.util.Locale.ROOT),
                    entry.getValue());
        }

        row.put("question_definitions",
                decode((String) row.get("question_definitions")));

        row.put("required_documents",
                decode((String) row.get("required_documents")));

        row.put("currency", "USD");

        return row;
    }

    public Object decode(String value) {
        try {
            return json.readValue(value, Object.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored requirements are invalid.", e);
        }
    }

    @Transactional
    public Map<String, Object> update(long id, Map<String, Object> actor, Map<String, Object> input) {
        access.editProgram(actor, Long.toString(id));
        db.queryForMap("SELECT id FROM programs WHERE id=? FOR UPDATE", id);
        if (!Set.of("tuition_resident", "tuition_nonresident", "other_requirements", "question_definitions",
                "required_documents").containsAll(input.keySet()))
            throw bad("Unknown program requirement field.");
        var current = read(id);
        current.putAll(input);
        BigDecimal resident = money(current.get("tuition_resident"));
        BigDecimal nonresident = money(current.get("tuition_nonresident"));
        Object other = current.get("other_requirements");
        if (!(other instanceof String text) || text.length() > 4000)
            throw bad("Other requirements must be text of at most 4000 characters.");
        validateQuestionDefinitions(current.get("question_definitions"), Set.of("international", "has_sponsor", "has_ta_ra", "requires_funding"));
        Object documents = current.get("required_documents");
        validateRequiredDocuments(documents);
        db.update(
                "UPDATE programs SET tuition_resident=?,tuition_nonresident=?,other_requirements=?,question_definitions=?,required_documents=? WHERE id=?",
                resident, nonresident, other, encode(current.get("question_definitions"), 16000),
                encode(documents, 1000), id);
        return read(id);
    }

    public void validateRequiredDocuments(Object documents) {
        if (!(documents instanceof List<?> list) || list.size() > 4 || list.stream().anyMatch(v -> !(v instanceof String)) || !DOCUMENT_TYPES.containsAll(list) || new HashSet<>(list).size() != list.size())
            throw bad("Choose distinct supported document types.");
    }

    private BigDecimal money(Object value) {
        if (value == null)
            return null; // Unknown is distinct from free tuition.
        try {
            var amount = new BigDecimal(value.toString()).setScale(2, java.math.RoundingMode.UNNECESSARY);
            if (amount.signum() < 0 || amount.compareTo(new BigDecimal("99999999.99")) > 0)
                throw bad("Invalid tuition amount.");
            return amount;
        } catch (NumberFormatException | ArithmeticException e) {
            throw bad("Tuition must be a nonnegative amount with at most two decimal places.");
        }
    }

    public List<Map<String, Object>> questions(long id) {
        return json.convertValue(read(id).get("question_definitions"), new TypeReference<List<Map<String, Object>>>() {
        });
    }

    public void validateQuestionDefinitions(Object value, Set<String> conditionFields) {
        if (!(value instanceof List<?> list) || list.size() > 30)
            throw bad("Provide at most 30 question definitions.");
        Set<String> ids = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> q)
                    || !Set.of("id", "label", "type", "required", "options", "min", "max", "max_length", "when")
                            .containsAll(q.keySet()))
                throw bad("Invalid question definition.");
            if (!(q.get("id") instanceof String id) || !id.matches("[a-z][a-z0-9_]{0,49}") || !ids.add(id))
                throw bad("Question IDs must be unique stable identifiers.");
            if (!(q.get("label") instanceof String label) || label.isBlank() || label.length() > 300
                    || !(q.get("required") instanceof Boolean))
                throw bad("Each question needs a label and boolean required flag.");
            if (!(q.get("type") instanceof String type)
                    || !Set.of("TEXT", "NUMBER", "BOOLEAN", "CHOICE").contains(type))
                throw bad("Unsupported question type.");
            if ("CHOICE".equals(q.get("type"))) {
                if (!(q.get("options") instanceof List<?> choices) || choices.isEmpty() || choices.size() > 30
                        || choices.stream().anyMatch(o -> !(o instanceof String s) || s.isBlank() || s.length() > 200)
                        || new HashSet<>(choices).size() != choices.size())
                    throw bad("Choice questions need distinct text options.");
            } else if (q.containsKey("options"))
                throw bad("Only choice questions accept options.");
            for (String bound : List.of("min", "max")) {
                if (q.containsKey(bound) && (!"NUMBER".equals(q.get("type")) || !(q.get(bound) instanceof Number)))
                    throw bad("Numeric bounds require numbers on NUMBER questions.");
            }
            if (q.containsKey("min") && q.containsKey("max")
                    && decimal(q.get("min")).compareTo(decimal(q.get("max"))) > 0)
                throw bad("Question minimum exceeds maximum.");
            if (q.containsKey("max_length") && (!"TEXT".equals(q.get("type"))
                    || !(q.get("max_length") instanceof Integer n) || n < 1 || n > 4000))
                throw bad("Text length must be 1–4000.");
            if (q.containsKey("when")) {
                if (!(q.get("when") instanceof Map<?, ?> when) || !when.keySet().equals(Set.of("field", "equals"))
                        || !(when.get("field") instanceof String field)
                        || !conditionFields.contains(field)
                        || !(when.get("equals") instanceof Boolean))
                    throw bad("Conditions require a supported boolean application field and equals value.");
            }
        }
    }

    static BigDecimal decimal(Object value) {
        return new BigDecimal(value.toString());
    }

    String encode(Object value, int limit) {
        try {
            String result = json.writeValueAsString(value);
            if (result.length() > limit)
                throw bad("Requirements exceed storage limits.");
            return result;
        } catch (JsonProcessingException e) {
            throw bad("Requirements must be valid JSON.");
        }
    }
}
