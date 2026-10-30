package edu.arizona.gdas;

import java.security.Principal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Validates, saves, and submits an applicant's current form in one transaction. */
@RestController
@RequestMapping("/api/applications")
public class ApplicationSubmissionController {
    private static final ZoneId ARIZONA_ZONE = ZoneId.of("America/Phoenix");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private record RequiredField(String key, String label) {}
    private static final List<RequiredField> REQUIRED_FIELDS = List.of(
        new RequiredField("full_name", "Full name"),
        new RequiredField("email", "Email"),
        new RequiredField("mailing_address", "Mailing address"),
        new RequiredField("phone", "Phone"),
        new RequiredField("degree", "Degree earned or pursuing"),
        new RequiredField("university", "University or institution"),
        new RequiredField("statement", "Personal statement"),
        new RequiredField("references", "References")
    );

    private final AdmissionsService admissions;
    private final AccessControl access;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public ApplicationSubmissionController(
        AdmissionsService admissions,
        AccessControl access,
        JdbcTemplate db,
        ObjectMapper json
    ) {
        this.admissions = admissions;
        this.access = access;
        this.db = db;
        this.json = json;
    }

    @PostMapping("/{id}/submit")
    @Transactional
    public ResponseEntity<Map<String, Object>> submit(
        Principal principal,
        @PathVariable long id,
        @RequestBody(required = false) Map<String, String> submittedFields
    ) throws JsonProcessingException {
        var user = admissions.active(principal.getName());
        access.requireRole(user, "STUDENT", "APPLICANT");
        var application = access.editApplication(id, user);
        if (!"UNDECIDED".equals(application.get("decision"))) {
            throw bad("This application already has a final decision.");
        }
        if (!"IN_PROCESS".equals(application.get("status"))) {
            throw bad("Only in-progress applications can be submitted.");
        }

        var program = db.queryForMap(
            "SELECT name,deadline FROM programs WHERE id=?",
            application.get("program_id")
        );
        if (((java.sql.Date) program.get("deadline")).toLocalDate().isBefore(LocalDate.now(ARIZONA_ZONE))) {
            throw bad("This application's deadline has passed.");
        }

        Map<String, Object> fields = json.readValue(
            (String) application.get("details"),
            new TypeReference<LinkedHashMap<String, Object>>() {}
        );
        if (submittedFields != null) {
            if (submittedFields.size() > 50
                || submittedFields.values().stream().anyMatch(value -> value == null || value.length() > 4000)) {
                throw bad("Application field too long.");
            }
            fields.putAll(submittedFields);
        }

        List<String> errors = validate(fields);
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of(
                "message", "Please correct the application fields listed below.",
                "errors", errors
            ));
        }

        String details = json.writeValueAsString(fields);
        if (details.length() > 20_000) {
            throw bad("Application is too large.");
        }
        Timestamp submittedAt = Timestamp.from(Instant.now());
        int updated = db.update(
            "UPDATE applications SET details=?,status='SUBMITTED',submitted_at=?,updated_at=? "
                + "WHERE id=? AND account_id=? AND status='IN_PROCESS' AND decision='UNDECIDED'",
            details,
            submittedAt,
            submittedAt,
            id,
            user.get("id")
        );
        if (updated != 1) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "The application changed before submission. Refresh and try again."
            );
        }

        db.update(
            "INSERT INTO messages(application_id,body) VALUES(?,?)",
            id,
            "Application submitted. Your information is now available for review."
        );
        return ResponseEntity.ok(Map.of(
            "application_id", id,
            "program_name", program.get("name"),
            "status", "SUBMITTED",
            "submitted_at", submittedAt.toInstant().toString(),
            "message", "Application submitted successfully."
        ));
    }

    private List<String> validate(Map<String, Object> fields) {
        List<String> errors = new ArrayList<>();
        for (var field : REQUIRED_FIELDS) {
            Object value = fields.get(field.key());
            if (!(value instanceof String text) || text.isBlank()) {
                errors.add(field.label() + " is required.");
            }
        }
        Object email = fields.get("email");
        if (email instanceof String text && !text.isBlank() && !EMAIL_PATTERN.matcher(text).matches()) {
            errors.add("Email must be a valid email address.");
        }
        Object references = fields.get("references");
        if (references instanceof String text && !text.isBlank()) {
            long count = text.lines().filter(line -> !line.isBlank()).count();
            if (count < 3) {
                errors.add("Provide at least three references, one per line.");
            }
        }
        return errors;
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
