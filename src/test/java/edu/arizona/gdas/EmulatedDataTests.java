package edu.arizona.gdas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:emulatedtests;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1","gdas.demo.enabled=true","gdas.demo.password=Test-demo-password-403"})
class EmulatedDataTests {
    @Autowired AdmissionsService service;
    @Autowired EmulatedDataSeeder seeder;
    @Autowired ObjectMapper json;
    @Test void fixturesCoverRolesStatesOfferingsAndUniversityDataSources(){
        var db=service.database();
        assertEquals(16,db.queryForObject("SELECT COUNT(*) FROM accounts",Integer.class));
        assertEquals(5,db.queryForObject("SELECT COUNT(*) FROM programs",Integer.class));
        assertEquals(7,db.queryForObject("SELECT COUNT(*) FROM applications",Integer.class));
        assertEquals(4,db.queryForObject("SELECT COUNT(DISTINCT program_id) FROM applications",Integer.class));
        assertEquals(Set.of("ADMIN","APPLICANT","ADVISOR","REVIEWER","IT","REFERENCE"),new HashSet<>(db.queryForList("SELECT DISTINCT role FROM accounts",String.class)));
        assertEquals(Set.of("IN_PROCESS","SUBMITTED","IN_REVIEW"),new HashSet<>(db.queryForList("SELECT DISTINCT status FROM applications",String.class)));
        assertEquals(Set.of("UNDECIDED","RECOMMEND","DENY","DEFER","INTENT_TO_MATRICULATE"),new HashSet<>(db.queryForList("SELECT DISTINCT decision FROM applications",String.class)));
        assertEquals(Set.of("Main","Online","Distance"),new HashSet<>(db.queryForList("SELECT DISTINCT campus FROM applications",String.class)));
        assertEquals(3,db.queryForObject("SELECT COUNT(*) FROM emulated_reviewer_assignments",Integer.class));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM emulated_active_students",Integer.class));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM emulated_active_students e JOIN applications a ON a.id=e.application_id WHERE a.decision='INTENT_TO_MATRICULATE'",Integer.class));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM emulated_reviewer_assignments e JOIN accounts a ON a.id=e.reviewer_id WHERE a.role<>'REVIEWER'",Integer.class));
    }
    @Test void demoAccountsAreSyntheticHashedAndIncludeNegativeCases(){
        for(var a:service.database().queryForList("SELECT * FROM accounts")) {
            assertTrue(a.get("email").toString().endsWith("@example.test"));assertNotEquals("Test-demo-password-403",a.get("password_hash"));
        }
        assertEquals(false,service.account("demo_pending").get("approved"));assertEquals(5,service.account("demo_locked").get("failures"));
        assertThrows(org.springframework.security.authentication.BadCredentialsException.class,()->service.authenticate("demo_pending","Test-demo-password-403"));
        assertThrows(org.springframework.security.authentication.BadCredentialsException.class,()->service.authenticate("demo_locked","Test-demo-password-403"));
    }
    @Test void rerunningSeederDoesNotDuplicateOrOverwriteRecords() throws Exception {
        var db=service.database();long id=((Number)service.account("demo_draft").get("id")).longValue();
        String before=db.queryForObject("SELECT details FROM applications WHERE account_id=?",String.class,id);
        db.update("UPDATE applications SET details='{}' WHERE account_id=?",id);
        try { seeder.run();assertEquals("{}",db.queryForObject("SELECT details FROM applications WHERE account_id=?",String.class,id));assertEquals(7,db.queryForObject("SELECT COUNT(*) FROM applications",Integer.class)); }
        finally {db.update("UPDATE applications SET details=? WHERE account_id=?",before,id);}
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM emulated_seed_history",Integer.class));
    }
    @Test void fixtureReferencesAndDatesAreInternallyConsistent() throws Exception {
        try(var in=new ClassPathResource("emulation/university-data.json").getInputStream()){
            var root=json.readTree(in);var keys=new HashSet<String>();var users=new HashSet<String>();
            for(var a:root.path("accounts"))assertTrue(users.add(a.path("username").asText()));
            for(var a:root.path("applications")){
                assertTrue(keys.add(a.path("key").asText()));assertTrue(users.contains(a.path("username").asText()));
                assertEquals("true",a.path("details").path("emulated").asText());
                assertEquals(a.path("status").asText().equals("IN_PROCESS"),a.path("submitted_at").isNull());
                assertEquals("PLACEHOLDERS_ONLY",a.path("details").path("document_state").asText());
            }
            for(var r:root.path("reviewer_assignments")){assertTrue(users.contains(r.path("username").asText()));assertTrue(keys.contains(r.path("application_key").asText()));}
            for(var a:root.path("active_students"))assertTrue(keys.contains(a.path("application_key").asText()));
        }
    }
}
