package edu.arizona.gdas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import static org.junit.jupiter.api.Assertions.*;

class BackendPersistenceTests {
    @TempDir Path directory;

    @Test void originalDatabaseMigratesAndRetainsTuitionDocumentsAndDraftsAcrossReopen() throws Exception {
        String url = "jdbc:h2:file:" + directory.resolve("admissions") + ";DATABASE_TO_LOWER=TRUE";
        var source = new DriverManagerDataSource(url, "sa", "");
        new ResourceDatabasePopulator(new ClassPathResource("baseline-schema.sql")).execute(source);
        var db = new JdbcTemplate(source);
        db.update("INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,question1,answer1,question2,answer2,role,approved) VALUES('owner','unused','Test','Owner','owner@example.test','555','First','unused','Second','unused','ADMIN',TRUE)");
        long account = db.queryForObject("SELECT id FROM accounts", Long.class);
        db.update("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact) VALUES('Legacy program','Masters','Engineering','Legacy description','Main','Fall 2027','Legacy requirements','2027-06-01',90,'Legacy question','contact@example.test')");
        long program = db.queryForObject("SELECT id FROM programs", Long.class);
        db.update("INSERT INTO applications(account_id,program_id,details) VALUES(?,?,?)", account, program, "{\"full_name\":\"Legacy applicant\",\"education_history\":\"Saved legacy text\"}");
        long application = db.queryForObject("SELECT id FROM applications", Long.class);
        var migration = new ResourceDatabasePopulator(new ClassPathResource("schema.sql"));
        migration.execute(source);
        var access = new AccessControl(db);
        var programs = new ProgramRequirementsService(db, new ObjectMapper(), access);
        var actor = db.queryForMap("SELECT * FROM accounts WHERE id=?", account);
        programs.update(program, actor, Map.of("tuition_resident", "500.25", "tuition_nonresident", "1100.99", "question_definitions", List.of(Map.of("id", "goals", "label", "Goals", "type", "TEXT", "required", true)), "required_documents", List.of("ESSAY")));
        var documents = new ApplicationDocumentService(db, access);
        long document = ((Number) documents.upload(application, actor, "TRANSCRIPT", BackendFixtures.pdf("transcript.pdf"), null).get("id")).longValue();
        // DriverManagerDataSource closes each connection; reopen through a new datasource,
        // then rerun startup SQL as Spring does after an application restart.
        var reopened = new DriverManagerDataSource(url, "sa", "");
        migration.execute(reopened);
        var nextDb = new JdbcTemplate(reopened);
        var nextPrograms = new ProgramRequirementsService(nextDb, new ObjectMapper(), new AccessControl(nextDb));
        assertEquals(new java.math.BigDecimal("500.25"), nextPrograms.read(program).get("tuition_resident"));
        assertEquals("Legacy question", nextDb.queryForObject("SELECT questions FROM programs WHERE id=?", String.class, program));
        assertEquals(1, nextPrograms.questions(program).size());
        assertTrue(nextDb.queryForObject("SELECT details FROM applications WHERE id=?", String.class, application).contains("Saved legacy text"));
        var nextDocuments = new ApplicationDocumentService(nextDb, new AccessControl(nextDb));
        assertArrayEquals(BackendFixtures.pdf("x.pdf").getBytes(), (byte[]) nextDocuments.download(application, document, actor).get("file_data"));
        assertEquals(1, nextDocuments.list(application, actor).size());
    }
}
