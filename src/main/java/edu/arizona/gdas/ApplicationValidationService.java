package edu.arizona.gdas;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static edu.arizona.gdas.AdmissionsService.bad;

@Service
public class ApplicationValidationService {
    public record FieldError(String field, String message) {}
    public static class ValidationException extends RuntimeException {
        private final List<FieldError> fieldErrors;
        public ValidationException(String message, List<FieldError> fieldErrors) {
            super(message);
            this.fieldErrors = List.copyOf(fieldErrors);
        }
        public List<FieldError> fieldErrors() { return fieldErrors; }
    }
    private final ObjectMapper json;
    private final JdbcTemplate db;
    private final ProgramRequirementsService requirements;
    public ApplicationValidationService(ObjectMapper json, JdbcTemplate db, ProgramRequirementsService requirements) {
        this.json = json; this.db = db; this.requirements = requirements;
    }

    public String serialize(Map<String, Object> fields) {
        if (fields.size() > 80) throw bad("Too many application fields.");
        checkShape(fields, 0);
        try {
            String result = json.writeValueAsString(fields);
            if (result.length() > 20000) throw bad("Application is too large.");
            return result;
        } catch (JsonProcessingException e) { throw bad("Invalid application JSON."); }
    }
    private void checkShape(Object value, int depth) {
        if (depth > 6) throw bad("Application data is nested too deeply.");
        if (value instanceof String text && text.length() > 4000) throw bad("Application field too long.");
        if (value instanceof Map<?, ?> map) {
            if (map.size() > 80) throw bad("Too many fields.");
            map.forEach((key, item) -> { if (!(key instanceof String s) || s.length() > 100) throw bad("Invalid field name."); checkShape(item, depth + 1); });
        } else if (value instanceof List<?> list) {
            if (list.size() > 50) throw bad("Too many records.");
            list.forEach(item -> checkShape(item, depth + 1));
        }
    }

    public void requireComplete(long applicationId, long programId, Map<String, Object> fields, String message) {
        var errors = validate(applicationId, programId, fields);
        if (!errors.isEmpty()) throw new ValidationException(message, errors);
    }

    public void associateSingleEducationTranscript(long applicationId, Map<String, Object> fields) {
        // A single education record can unambiguously use the first uploaded transcript.
        if (!(fields.get("education") instanceof List<?> education) || education.size() == 1) {
            var transcripts = db.queryForList(
                "SELECT id FROM application_documents WHERE application_id=? AND document_type='TRANSCRIPT' ORDER BY id LIMIT 1",
                Long.class,
                applicationId
            );
            if (!transcripts.isEmpty()) {
                db.update(
                    "MERGE INTO education_transcripts(application_id,education_index,document_id) KEY(application_id,education_index,document_id) VALUES(?,0,?)",
                    applicationId,
                    transcripts.get(0)
                );
            }
        }
    }

    public List<FieldError> validate(long applicationId, long programId, Map<String, Object> f) {
        List<FieldError> errors = new ArrayList<>();
        for (String key : List.of("full_name", "email", "mailing_address", "phone", "date_of_birth", "citizenship", "country_of_birth", "residence", "ethnicity", "statement")) requireText(f, key, key, errors);
        if (!text(f.get("email")).isBlank() && !EmailAddressValidator.isValid(text(f.get("email")))) error(errors, "email", "Email must be a valid email address.");
        if (!text(f.get("ethnicity")).isBlank() && !Set.of("Caucasian", "Hispanic", "Black", "European", "Asian", "Indian", "American Indian", "Arabic/Middle Eastern", "Other").contains(text(f.get("ethnicity")))) error(errors, "ethnicity", "Choose a supported ethnicity value.");
        date(f.get("date_of_birth"), "date_of_birth", true, errors);
        for (String key : List.of("military", "tuition", "international", "has_sponsor", "has_ta_ra", "requires_funding")) {
            if (bool(f.get(key)) == null) error(errors, key, "Choose true or false.");
        }
        if (Boolean.TRUE.equals(bool(f.get("has_sponsor")))) {
            requireText(f, "sponsor_name", "sponsor_name", errors); requireText(f, "sponsor_contact", "sponsor_contact", errors);
        }
        if (Boolean.TRUE.equals(bool(f.get("has_ta_ra")))) requireText(f, "ta_ra_details", "ta_ra_details", errors);
        if (Boolean.TRUE.equals(bool(f.get("requires_funding"))) && bool(f.get("tuition_scholarship_sufficient")) == null) error(errors, "tuition_scholarship_sufficient", "Choose true or false.");
        if (Boolean.TRUE.equals(bool(f.get("international")))) {
            try { YearMonth.parse(text(f.get("english_test_date"))); } catch (java.time.format.DateTimeParseException e) { error(errors, "english_test_date", "Use YYYY-MM for the English test date."); }
            number(f.get("english_score"), "english_score", BigDecimal.ZERO, null, errors);
            // Visa remains optional: applicants may not yet have one.
        }
        education(f, errors);
        references(f, errors);
        questions(programId, f, errors);
        var required = new HashSet<>(List.of("TRANSCRIPT", "RESUME"));
        Object extra = requirements.read(programId).get("required_documents");
        if (extra instanceof List<?> list) for (Object type : list) required.add(type.toString());
        if (Boolean.TRUE.equals(bool(f.get("international")))) required.add("ENGLISH_TEST");
        var uploaded = db.queryForList("SELECT DISTINCT document_type FROM application_documents WHERE application_id=?", String.class, applicationId);
        required.stream().sorted().filter(type -> !uploaded.contains(type)).forEach(type -> error(errors, "documents." + type, "Upload a " + type + " supporting document."));
        if(f.get("education") instanceof List<?> education && education.size()>1){
            var associated=db.queryForList("SELECT DISTINCT education_index FROM education_transcripts WHERE application_id=?",Integer.class,applicationId);
            for(int i=0;i<education.size();i++)if(!associated.contains(i))error(errors,"education."+i+".transcript","Associate an official transcript with education record "+(i+1)+".");
        }
        return errors;
    }

    private void education(Map<String, Object> f, List<FieldError> errors) {
        Object records = f.get("education");
        if (records == null) { validateEducation(f, "", errors); return; }
        if (!(records instanceof List<?> list) || list.isEmpty() || list.size() > 20) { error(errors, "education", "Provide 1–20 education records."); return; }
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof Map<?, ?> entry)) { error(errors, "education." + i, "Provide an education object."); continue; }
            validateEducation(entry, "education." + i + ".", errors);
        }
    }
    private void validateEducation(Map<?, ?> record, String prefix, List<FieldError> errors) {
        for (String key : List.of("degree", "university", "degree_type", "degree_start", "degree_received")) requireText(record, key, prefix + key, errors);
        LocalDate start = date(record.get("degree_start"), prefix + "degree_start", false, errors);
        LocalDate end = date(record.get("degree_received"), prefix + "degree_received", false, errors);
        if (start != null && end != null && end.isBefore(start)) error(errors, prefix + "degree_received", "Graduation cannot precede the start date.");
        number(record.get("credits"), prefix + "credits", BigDecimal.ZERO, null, errors);
        BigDecimal scale = new BigDecimal("4");
        if (record.get("gpa_scale") != null) {
            try {
                scale = ProgramRequirementsService.decimal(record.get("gpa_scale"));
                if (scale.signum() <= 0 || scale.compareTo(new BigDecimal("100")) > 0) throw new NumberFormatException();
            } catch (NumberFormatException e) { error(errors, prefix + "gpa_scale", "GPA scale must be greater than zero and at most 100."); scale = new BigDecimal("4"); }
        }
        number(record.get("gpa"), prefix + "gpa", BigDecimal.ZERO, scale, errors);
    }
    private void references(Map<String, Object> f, List<FieldError> errors) {
        if (!(f.get("reference_contacts") instanceof List<?> list) || list.size() < 3 || list.size() > 20) { error(errors, "reference_contacts", "Provide 3–20 structured reference contacts with name, title, affiliation and email."); return; }
        Set<String> emails = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            String prefix = "reference_contacts." + i + ".";
            if (!(list.get(i) instanceof Map<?, ?> contact)) { error(errors, prefix, "Provide a reference object."); continue; }
            for (String key : List.of("name", "title", "affiliation", "email")) requireText(contact, key, prefix + key, errors);
            String email = text(contact.get("email"));
            if (!EmailAddressValidator.isValid(email)) error(errors, prefix + "email", "Provide a valid email.");
            else if (!emails.add(email.toLowerCase(Locale.ROOT))) error(errors, prefix + "email", "Each reference must have a distinct email.");
        }
    }
    private void questions(long programId, Map<String, Object> fields, List<FieldError> errors) {
        validateQuestionAnswers(requirements.questions(programId), fields, errors);
    }
    public void validateQuestionAnswers(List<Map<String, Object>> questions, Map<String, Object> fields, List<FieldError> errors) {
        Object supplied = fields.get("answers");
        Map<?, ?> answers = supplied instanceof Map<?, ?> map ? map : Map.of();
        if (supplied != null && !(supplied instanceof Map<?, ?>)) error(errors, "answers", "Provide an object keyed by question ID.");
        Set<String> ids = new HashSet<>();
        for (var q : questions) {
            String id = q.get("id").toString(), path = "answers." + id; ids.add(id);
            boolean active = true;
            if (q.get("when") instanceof Map<?, ?> when) active = Objects.equals(bool(fields.get(when.get("field"))), when.get("equals"));
            Object answer = answers.get(id);
            if (!active) continue; // Hidden answers may be retained in drafts without becoming required.
            if (answer == null || answer instanceof String s && s.isBlank()) {
                if (Boolean.TRUE.equals(q.get("required"))) error(errors, path, q.get("label") + " is required.");
                continue;
            }
            switch (q.get("type").toString()) {
                case "TEXT" -> { if (!(answer instanceof String text) || text.length() > ((Number) q.getOrDefault("max_length", 4000)).intValue()) error(errors, path, "Provide text within the allowed length."); }
                case "BOOLEAN" -> { if (!(answer instanceof Boolean)) error(errors, path, "Provide a boolean answer."); }
                case "CHOICE" -> { if (!((List<?>) q.get("options")).contains(answer)) error(errors, path, "Choose one of the allowed options."); }
                case "NUMBER" -> {
                    if (!(answer instanceof Number)) error(errors, path, "Provide a numeric answer.");
                    else number(answer, path, q.containsKey("min") ? ProgramRequirementsService.decimal(q.get("min")) : null, q.containsKey("max") ? ProgramRequirementsService.decimal(q.get("max")) : null, errors);
                }
                default -> throw new IllegalStateException("Unsupported stored question type.");
            }
        }
        for (Object key : answers.keySet()) if (!ids.contains(key)) error(errors, "answers." + key, "Unknown question.");
    }
    static String text(Object value) { return value instanceof String s ? s.trim() : ""; }
    static void requireText(Map<?, ?> fields, String key, String path, List<FieldError> errors) {
        if (text(fields.get(key)).isBlank()) error(errors, path, key.replace('_', ' ') + " is required.");
    }
    static Boolean bool(Object value) {
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "true", "yes", "y" -> true; case "false", "no", "n" -> false; default -> null;
        };
        return null;
    }
    private LocalDate date(Object value, String field, boolean past, List<FieldError> errors) {
        if (text(value).isBlank()) return null;
        try {
            LocalDate result = LocalDate.parse(text(value));
            if (past && result.isAfter(LocalDate.now(ZoneId.of("America/Phoenix")))) error(errors, field, "Date of birth cannot be in the future.");
            return result;
        } catch (java.time.format.DateTimeParseException e) { error(errors, field, "Use a valid YYYY-MM-DD date."); return null; }
    }
    private void number(Object value, String field, BigDecimal min, BigDecimal max, List<FieldError> errors) {
        try {
            if (!(value instanceof Number) && !(value instanceof String)) throw new NumberFormatException();
            BigDecimal n = ProgramRequirementsService.decimal(value);
            if ((min != null && n.compareTo(min) < 0) || (max != null && n.compareTo(max) > 0)) throw new NumberFormatException();
        } catch (NumberFormatException e) { error(errors, field, "Provide a number within the allowed range."); }
    }
    private static void error(List<FieldError> errors, String field, String message) { errors.add(new FieldError(field, message)); }
}

