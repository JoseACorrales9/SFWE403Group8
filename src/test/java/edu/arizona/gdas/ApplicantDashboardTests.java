package edu.arizona.gdas;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties={"GDAS_ADMIN_PASSWORD=Test-bootstrap-password","spring.datasource.url=jdbc:h2:mem:dashboard;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class ApplicantDashboardTests {
    @Autowired AdmissionsService accounts;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    long aliceApplication, bobApplication, programId;
    final LocalDate today = LocalDate.now(ZoneId.of("America/Phoenix"));

    @BeforeEach void setup() {
        var db = accounts.database();
        for (String table : List.of("education_transcripts","registrar_notifications","admitted_students","decision_letters","staff_messages","notification_outbox","application_payments","support_tickets","application_documents","invitation_deliveries", "recommendation_invitation_details", "application_requests", "application_reviews", "recommendation_letters", "application_reviewers",
                "program_advisors", "invitations", "messages", "applications", "account_reviews")) db.update("DELETE FROM " + table);
        db.update("DELETE FROM accounts WHERE username<>'admin'");
        for (String name : List.of("alice", "bob", "advisor", "reviewer")) {
            accounts.register(Map.of("username", name, "password", "Test-password-403", "first_name", "Test", "last_name", "Person",
                "email", name + "@example.test", "phone", "555-0100", "question1", "First?", "answer1", "first", "question2", "Second?", "answer2", "second"));
            db.update("UPDATE accounts SET approved=TRUE WHERE username=?", name);
        }
        db.update("UPDATE accounts SET role='ADVISOR' WHERE username='advisor'");
        db.update("UPDATE accounts SET role='REVIEWER' WHERE username='reviewer'");
        var programs = db.queryForList("SELECT id FROM programs ORDER BY id", Long.class);
        programId = programs.get(0);
        db.update("UPDATE programs SET deadline=? WHERE id=?", Date.valueOf(today.plusDays(7)), programId);
        aliceApplication = createApplication("alice", programId);
        bobApplication = createApplication("bob", programs.get(1));
        db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)", programId, accountId("advisor"));
        db.update("INSERT INTO application_reviewers(application_id,account_id) VALUES(?,?)", aliceApplication, accountId("reviewer"));
    }

    long accountId(String name) { return ((Number) accounts.account(name).get("id")).longValue(); }
    long createApplication(String name, long program) {
        accounts.database().update("INSERT INTO applications(account_id,program_id) VALUES(?,?)", accountId(name), program);
        return accounts.database().queryForObject("SELECT MAX(id) FROM applications", Long.class);
    }
    ResultActions read(String name, String path) throws Exception {
        return mvc.perform(get(path).with(user(name).roles("ADMIN")));
    }
    ResultActions write(String name, String path, Object body) throws Exception {
        return mvc.perform(post(path).with(user(name).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(body)));
    }
    String path(long id) { return "/api/applications/" + id; }
    long request(long application, String body, String deadline) throws Exception {
        write("admin", path(application) + "/requests", Map.of("body", body, "due_date", deadline)).andExpect(status().isOk());
        return accounts.database().queryForObject("SELECT MAX(id) FROM application_requests", Long.class);
    }

    @Test void dashboardContainsOnlyTheCurrentApplicantsApplicationsAndExplicitFields() throws Exception {
        request(bobApplication, "Private request for Bob", today.toString());
        accounts.database().update("INSERT INTO messages(application_id,body) VALUES(?,?)", bobApplication, "Private message for Bob");
        var response = read("alice", "/api/dashboard?account_id=" + accountId("bob"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(aliceApplication)).andExpect(jsonPath("$[0].program_name").isNotEmpty())
            .andExpect(jsonPath("$[0].program_deadline").value(today.plusDays(7).toString()))
            .andExpect(jsonPath("$[0].status").value("IN_PROCESS")).andExpect(jsonPath("$[0].status_label").value("In process"))
            .andExpect(jsonPath("$[0].decision_label").value("Undecided")).andExpect(jsonPath("$[0].outstanding_count").value(0))
            .andExpect(jsonPath("$[0].messages").isEmpty()).andExpect(jsonPath("$[0].requests").isEmpty()).andReturn().getResponse().getContentAsString();
        assertFalse(response.contains("Private"));
        var fields = new HashSet<String>();json.readTree(response).get(0).fieldNames().forEachRemaining(fields::add);
        assertEquals(Set.of("id","program_id","status","decision","updated_at","program_name","term","campus","program_deadline",
            "status_label","decision_label","deadline_state","requests","outstanding_count","messages","intent","accepted_at"), fields);
        read("bob", "/api/dashboard").andExpect(jsonPath("$[0].id").value(bobApplication));
        accounts.database().update("UPDATE accounts SET role='APPLICANT' WHERE username='alice'");
        read("alice", "/api/dashboard").andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(aliceApplication));
        accounts.database().update("UPDATE applications SET account_id=? WHERE id=?", accountId("bob"), aliceApplication);
        read("alice", "/api/dashboard").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test void statusAndDecisionLabelsFollowCanonicalWritesAndRefreshImmediately() throws Exception {
        write("admin", path(aliceApplication)+"/status", Map.of("status","SUBMITTED")).andExpect(status().isBadRequest());
        write("admin", path(aliceApplication)+"/status", Map.of("status","IN_REVIEW","due_date",today.plusDays(3).toString())).andExpect(status().isBadRequest());
        write("alice", path(aliceApplication), BackendFixtures.completeApplication()).andExpect(status().isOk());
        BackendFixtures.supportingDocuments(mvc, "alice", aliceApplication);
        write("admin", path(aliceApplication)+"/status", Map.of("status","SUBMITTED")).andExpect(status().isOk());
        read("alice", path(aliceApplication)+"/summary").andExpect(jsonPath("$.status").value("SUBMITTED")).andExpect(jsonPath("$.status_label").value("Submitted"));
        write("admin", path(aliceApplication)+"/status", Map.of("status","IN_REVIEW")).andExpect(status().isBadRequest());
        write("admin", path(aliceApplication)+"/status", Map.of("status","IN_REVIEW","due_date",today.plusDays(3).toString())).andExpect(status().isOk());
        read("alice", path(aliceApplication)+"/summary").andExpect(jsonPath("$.status").value("IN_REVIEW")).andExpect(jsonPath("$.status_label").value("In review"));
        write("admin", path(aliceApplication)+"/status", Map.of("status","IN_PROCESS")).andExpect(status().isOk());
        read("alice", path(aliceApplication)+"/summary").andExpect(jsonPath("$.status").value("IN_PROCESS")).andExpect(jsonPath("$.status_label").value("In process"));
        for (String[] decision : new String[][]{{"ADMIT","Admitted"},{"DENY","Denied"},{"DEFER","Deferred"}}) {
            accounts.database().update("DELETE FROM decision_letters WHERE application_id=?",aliceApplication);
            accounts.database().update("UPDATE applications SET decision='UNDECIDED',department_decision='RECOMMEND',status='SUBMITTED' WHERE id=?", aliceApplication);
            write("admin", path(aliceApplication)+"/decision", Map.of("decision",decision[0])).andExpect(status().isOk());
            read("alice", "/api/dashboard").andExpect(jsonPath("$[0].decision").value(decision[0])).andExpect(jsonPath("$[0].decision_label").value(decision[1]));
        }
        read("alice", path(aliceApplication)+"/messages").andExpect(jsonPath("$.length()").value(6))
            .andExpect(jsonPath("$[0].body").value("Application status updated to Submitted by admin."))
            .andExpect(jsonPath("$[5].body").value("Final admission decision: Deferred. Recorded by admin."));
    }

    @Test void outstandingRequestsShowDeadlinesAndResolutionRemainsInHistory() throws Exception {
        long overdue = request(aliceApplication, "Provide the missing transcript using the admissions contact.", today.minusDays(1).toString());
        request(aliceApplication, "Confirm your address.", today.toString());
        request(aliceApplication, "Provide your updated statement.", today.plusDays(3).toString());
        request(aliceApplication, "Contact the program office.", "");
        read("alice", path(aliceApplication)+"/summary").andExpect(jsonPath("$.outstanding_count").value(4))
            .andExpect(jsonPath("$.requests[0].deadline_state").value("OVERDUE"))
            .andExpect(jsonPath("$.requests[1].deadline_state").value("TODAY"))
            .andExpect(jsonPath("$.requests[2].deadline_state").value("UPCOMING"))
            .andExpect(jsonPath("$.requests[3].deadline_state").value("NONE"))
            .andExpect(jsonPath("$.requests[0].created_at").isNotEmpty());
        write("advisor", path(aliceApplication)+"/requests/"+overdue+"/resolve", Map.of()).andExpect(status().isOk());
        var audit = accounts.database().queryForMap("SELECT resolved_by,resolved_at FROM application_requests WHERE id=?", overdue);
        assertEquals(accountId("advisor"), audit.get("resolved_by"));assertNotNull(audit.get("resolved_at"));
        write("advisor", path(aliceApplication)+"/requests/"+overdue+"/resolve", Map.of()).andExpect(status().isOk());
        assertEquals(audit, accounts.database().queryForMap("SELECT resolved_by,resolved_at FROM application_requests WHERE id=?", overdue));
        read("alice", "/api/dashboard").andExpect(jsonPath("$[0].outstanding_count").value(3))
            .andExpect(jsonPath("$[0].requests[3].status").value("RESOLVED"))
            .andExpect(jsonPath("$[0].requests[3].deadline_state").value("RESOLVED"));
        accounts.database().update("UPDATE programs SET deadline=? WHERE id=?", Date.valueOf(today), programId);
        read("alice", "/api/dashboard").andExpect(jsonPath("$[0].deadline_state").value("TODAY"));
        accounts.database().update("UPDATE programs SET deadline=? WHERE id=?", Date.valueOf(today.minusDays(1)), programId);
        read("alice", "/api/dashboard").andExpect(jsonPath("$[0].deadline_state").value("OVERDUE"));
    }

    @Test void internalReviewerCommentsAndLettersAreAbsentFromEveryApplicantReadPath() throws Exception {
        String secret = "INTERNAL_REVIEW_SENTINEL";
        accounts.database().update("INSERT INTO application_reviews(application_id,reviewer_id,comments,recommendation,review_status) VALUES(?,?,?,?,?)",
            aliceApplication, accountId("reviewer"), secret, "RECOMMEND", "COMPLETED");
        accounts.database().update("INSERT INTO invitations(application_id,email,token_hash,expires_at) VALUES(?,?,?,CURRENT_TIMESTAMP)", aliceApplication,"ref@example.test","test-token-hash");
        long invitation = accounts.database().queryForObject("SELECT MAX(id) FROM invitations", Long.class);
        accounts.database().update("INSERT INTO recommendation_letters(invitation_id,reference_id,body) VALUES(?,?,?)", invitation,accountId("reviewer"),"CONFIDENTIAL_LETTER_SENTINEL");
        write("advisor", path(aliceApplication)+"/messages", Map.of("body","Your application is being reviewed.")).andExpect(status().isOk());
        request(aliceApplication, "Please confirm your address.", today.toString());
        for (String route : List.of("/api/dashboard","/api/applications",path(aliceApplication),path(aliceApplication)+"/summary",path(aliceApplication)+"/messages",path(aliceApplication)+"/requests")) {
            String response = read("alice",route).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertFalse(response.contains(secret), route);assertFalse(response.contains("CONFIDENTIAL_LETTER_SENTINEL"), route);
            assertFalse(response.contains("reviewer_id"), route);assertFalse(response.contains("recommendation\""), route);
        }
        read("alice",path(aliceApplication)+"/reviews").andExpect(status().isForbidden());
        read("alice",path(aliceApplication)+"/letters").andExpect(status().isForbidden());
        read("reviewer",path(aliceApplication)+"/reviews").andExpect(status().isOk()).andExpect(jsonPath("$[0].comments").value(secret));
    }

    @Test void recordAuthorizationAppliesToReadsRequestCreationAndResolution() throws Exception {
        long bobRequest = request(bobApplication,"Bob only",today.toString());
        for (String suffix : List.of("/summary","/requests","/messages")) {
            read("alice",path(bobApplication)+suffix).andExpect(status().isForbidden());
            read("advisor",path(bobApplication)+suffix).andExpect(status().isForbidden());
            read("reviewer",path(bobApplication)+suffix).andExpect(status().isForbidden());
        }
        write("advisor",path(aliceApplication)+"/requests",Map.of("body","Please provide a current address.")).andExpect(status().isOk());
        for (String name : List.of("alice","reviewer")) {
            write(name,path(aliceApplication)+"/requests",Map.of("body","Unauthorized")).andExpect(status().isForbidden());
            write(name,path(aliceApplication)+"/requests/"+bobRequest+"/resolve",Map.of()).andExpect(status().isForbidden());
        }
        write("advisor",path(bobApplication)+"/requests",Map.of("body","Unauthorized")).andExpect(status().isForbidden());
        write("advisor",path(bobApplication)+"/requests/"+bobRequest+"/resolve",Map.of()).andExpect(status().isForbidden());
        write("admin",path(aliceApplication)+"/requests/"+bobRequest+"/resolve",Map.of()).andExpect(status().isNotFound());
        accounts.database().update("DELETE FROM program_advisors WHERE account_id=?",accountId("advisor"));
        write("advisor",path(aliceApplication)+"/requests",Map.of("body","Revoked access")).andExpect(status().isForbidden());
        assertEquals("OPEN",accounts.database().queryForObject("SELECT status FROM application_requests WHERE id=?",String.class,bobRequest));
    }

    @Test void dashboardRequiresAnActiveApplicantAndMutationRequiresCsrf() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        read("admin","/api/dashboard").andExpect(status().isForbidden());
        for (String role : List.of("ADVISOR","REVIEWER","IT","REFERENCE")) {
            accounts.database().update("UPDATE accounts SET role=? WHERE username='reviewer'",role);
            read("reviewer","/api/dashboard").andExpect(status().isForbidden());
        }
        accounts.database().update("UPDATE accounts SET approved=FALSE WHERE username='alice'");
        read("alice","/api/dashboard").andExpect(status().isForbidden());
        read("alice",path(aliceApplication)+"/summary").andExpect(status().isForbidden());
        accounts.database().update("UPDATE accounts SET approved=TRUE,failures=5 WHERE username='alice'");
        read("alice","/api/dashboard").andExpect(status().isForbidden());
        for (String endpoint : List.of(path(aliceApplication)+"/requests",path(aliceApplication)+"/requests/1/resolve")) {
            mvc.perform(post(endpoint).with(user("admin")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
            mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
        }
    }

    @Test void invalidRequestsDoNotPersistAndMissingApplicationsReturnNotFound() throws Exception {
        for (Map<String,String> input : List.of(Map.of("body",""),Map.of("body","x".repeat(2001)),Map.of("body","Valid","due_date","not-a-date"),Map.of("body","Valid","status","RESOLVED")))
            write("admin",path(aliceApplication)+"/requests",input).andExpect(status().isBadRequest());
        write("admin",path(-1)+"/requests",Map.of("body","Missing application")).andExpect(status().isNotFound());
        read("alice",path(-1)+"/summary").andExpect(status().isNotFound());
        assertEquals(0,accounts.database().queryForObject("SELECT COUNT(*) FROM application_requests",Integer.class));
    }
}

