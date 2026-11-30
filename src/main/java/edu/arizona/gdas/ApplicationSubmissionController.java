package edu.arizona.gdas;

import java.security.Principal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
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
    private final AdmissionsService admissions;
    private final AccessControl access;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ApplicationValidationService validation;

    public ApplicationSubmissionController(
        AdmissionsService admissions,
        AccessControl access,
        JdbcTemplate db,
        ObjectMapper json,
        ApplicationValidationService validation
    ) {
        this.admissions = admissions;
        this.access = access;
        this.db = db;
        this.json = json;
        this.validation = validation;
    }

    @PostMapping("/{id}/submit")
    @Transactional
    public ResponseEntity<Map<String, Object>> submit(
        Principal principal,
        @PathVariable long id,
        @RequestBody(required = false) Map<String, Object> submittedFields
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
            validation.serialize(submittedFields);
            if(submittedFields.containsKey("education")&&!java.util.Objects.equals(fields.get("education"),submittedFields.get("education")))db.update("DELETE FROM education_transcripts WHERE application_id=?",id);
            fields.putAll(submittedFields);
        }

        String details = validation.serialize(fields);
        var errors = validation.validate(id, ((Number) application.get("program_id")).longValue(), fields);
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of(
                "message", "Please correct the application fields listed below.",
                "errors", errors.stream().map(ApplicationValidationService.FieldError::message).toList(),
                "field_errors", errors
            ));
        }

        // A single education record can unambiguously use the first uploaded transcript.
        if(!(fields.get("education") instanceof java.util.List<?> education)||education.size()==1){
            var transcripts=db.queryForList("SELECT id FROM application_documents WHERE application_id=? AND document_type='TRANSCRIPT' ORDER BY id LIMIT 1",Long.class,id);
            if(!transcripts.isEmpty())db.update("MERGE INTO education_transcripts(application_id,education_index,document_id) KEY(application_id,education_index,document_id) VALUES(?,0,?)",id,transcripts.get(0));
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

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}

