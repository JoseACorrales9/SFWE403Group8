package edu.arizona.gdas;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in, deterministic fixture import. It does not implement lifecycle transitions. */
@Component
@Order(1)
@ConditionalOnProperty(name="gdas.demo.enabled", havingValue="true")
public class EmulatedDataSeeder implements CommandLineRunner {
    private final AdmissionsService service;
    private final ProgramService programs;
    private final ObjectMapper json;
    private final String password;
    public EmulatedDataSeeder(AdmissionsService service, ProgramService programs,
            ObjectMapper json, @Value("${gdas.demo.password:}") String password) {
        this.service = service; this.programs = programs; this.json = json; this.password = password;
    }
    @Override
    @Transactional
    public void run(String... args) throws Exception {
        JsonNode root;
        try (var in = new ClassPathResource("emulation/university-data.json").getInputStream()) {
            root = json.readTree(in);
        }
        var db = service.database();
        String version = root.path("fixture_version").asText();
        if (db.queryForObject("SELECT COUNT(*) FROM emulated_seed_history WHERE fixture_version=?", Integer.class, version) > 0) return;
        AdmissionsService.password(password);
        // Fail rather than replacing pre-existing accounts/programs that happen to use fixture names.
        for (var a : root.path("accounts"))
            if (db.queryForObject("SELECT COUNT(*) FROM accounts WHERE username=?", Integer.class, a.path("username").asText()) > 0)
                throw new IllegalStateException("Demo fixture username collision. Use a separate demo database.");
        for (var p : root.path("programs"))
            if (db.queryForObject("SELECT COUNT(*) FROM programs WHERE name=?", Integer.class, p.path("name").asText()) > 0)
                throw new IllegalStateException("Demo fixture program collision. Use a separate demo database.");
        for (var a : root.path("accounts")) {
            var fields = new HashMap<String,String>();
            for (String key : List.of("username","first_name","last_name","email","phone")) fields.put(key, a.path(key).asText());
            fields.put("password", password);
            fields.put("question1", "Demo recovery is disabled; ask the demo administrator.");
            fields.put("answer1", UUID.randomUUID().toString());
            fields.put("question2", "Use administrator password maintenance for this fixture.");
            fields.put("answer2", UUID.randomUUID().toString());
            service.register(fields);
            db.update("UPDATE accounts SET role=?,approved=?,failures=? WHERE username=?",
                    a.path("role").asText(), a.path("approved").asBoolean(), a.path("locked").asBoolean() ? 5 : 0,
                    a.path("username").asText());
        }
        var admin = db.queryForMap("SELECT * FROM accounts WHERE username='admin'");
        for (var p : root.path("programs")) programs.save(admin, json.treeToValue(p, ProgramService.ProgramInput.class));
        for (var a : root.path("accounts")) if ("ADVISOR".equals(a.path("role").asText())) {
            var colleges = new ArrayList<String>(); var assigned = new ArrayList<Long>();
            for (var c : a.path("creation_colleges")) colleges.add(c.asText());
            for (var p : a.path("assigned_programs")) assigned.add(programId(p.asText()));
            programs.setAccess(accountId(a.path("username").asText()), new ProgramService.AccessInput(colleges, assigned));
        }
        var applications = new HashMap<String,Long>();
        for (var a : root.path("applications")) {
            db.update("INSERT INTO applications(account_id,program_id,campus,term,status,decision,details,submitted_at) VALUES(?,?,?,?,?,?,?,?)",
                    accountId(a.path("username").asText()), programId(a.path("program_name").asText()),
                    a.path("campus").asText(), a.path("term").asText(), a.path("status").asText(), a.path("decision").asText(),
                    json.writeValueAsString(a.path("details")), a.path("submitted_at").isNull() ? null : Timestamp.valueOf(a.path("submitted_at").asText().replace('T',' ')));
            long id = db.queryForObject("SELECT MAX(id) FROM applications WHERE account_id=?", Long.class, accountId(a.path("username").asText()));
            applications.put(a.path("key").asText(), id);
            db.update("INSERT INTO messages(application_id,body) VALUES(?,?)", id,
                    "Emulated fixture only: " + a.path("status").asText() + " / " + a.path("decision").asText() + ". No workflow or external delivery was executed.");
        }
        for (var r : root.path("reviewer_assignments"))
            db.update("INSERT INTO emulated_reviewer_assignments(reviewer_id,application_id,recommendation) VALUES(?,?,?)",
                    accountId(r.path("username").asText()), applications.get(r.path("application_key").asText()), r.path("recommendation").asText());
        for (var a : root.path("active_students"))
            db.update("INSERT INTO emulated_active_students(student_key,application_id,term) VALUES(?,?,?)",
                    a.path("student_key").asText(), applications.get(a.path("application_key").asText()), a.path("term").asText());
        db.update("INSERT INTO emulated_seed_history(fixture_version) VALUES(?)", version);
    }
    private long accountId(String username) { return ((Number) service.account(username).get("id")).longValue(); }
    private long programId(String name) {
        return service.database().queryForObject("SELECT id FROM programs WHERE name=?", Long.class, name);
    }
}
