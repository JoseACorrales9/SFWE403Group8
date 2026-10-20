package edu.arizona.gdas;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties = { "spring.datasource.url=jdbc:h2:mem:tests;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1" })
@AutoConfigureMockMvc
class AdmissionsTests {
    @Autowired
    AdmissionsService s;
    @Autowired
    MockMvc mvc;

    Map<String, String> registration(String name) {
        return Map.of("username", name, "password", "Test-password-403", "first_name", "Test", "last_name", "Applicant",
                "email", "test@example.test", "phone", "555-0100", "question1", "First question?", "answer1",
                "answerone", "question2", "Second question?", "answer2", "answertwo");
    }

    void create(String name) {
        s.register(registration(name));
    }

    void enable(String name) {
        s.database().update("UPDATE accounts SET approved=TRUE WHERE username=?", name);
    }

    @BeforeEach
    void clean() {
        s.database().update("DELETE FROM invitations");
        s.database().update("DELETE FROM messages");
        s.database().update("DELETE FROM applications");
        s.database().update("DELETE FROM accounts WHERE username<>'admin'");
    }

    @Test
    void registrationIsPendingAndHashesSecrets() {
        create("alice");
        var u = s.account("alice");
        assertEquals("APPLICANT", u.get("role"));
        assertEquals(false, u.get("approved"));
        assertNotEquals("Test-password-403", u.get("password_hash"));
        assertTrue(s.passwordEncoder().matches("answerone", (String) u.get("answer1")));
        assertThrows(BadCredentialsException.class, () -> s.authenticate("alice", "Test-password-403"));
    }

    @Test
    void fifthFailureLocksEvenCorrectPassword() {
        create("alice");
        enable("alice");
        for (int i = 0; i < 5; i++)
            assertThrows(BadCredentialsException.class, () -> s.authenticate("alice", "wrong"));
        assertEquals(5, s.account("alice").get("failures"));
        assertThrows(BadCredentialsException.class, () -> s.authenticate("alice", "Test-password-403"));
    }

    @Test
    void successfulLoginClearsFailures() {
        create("alice");
        enable("alice");
        assertThrows(BadCredentialsException.class, () -> s.authenticate("alice", "wrong"));
        s.authenticate("alice", "Test-password-403");
        assertEquals(0, s.account("alice").get("failures"));
    }

    @Test
    void recoveryNeedsBothAnswers() {
        create("alice");
        assertThrows(Exception.class, () -> s.recover(Map.of("username", "alice", "answer1", "answerone", "answer2",
                "wrong", "password", "Changed-password-403")));
        s.recover(Map.of("username", "alice", "answer1", "answerone", "answer2", "answertwo", "password",
                "Changed-password-403"));
        assertTrue(
                s.passwordEncoder().matches("Changed-password-403", (String) s.account("alice").get("password_hash")));
    }

    @Test
    void anonymousAndCsrfRequestsDenied() throws Exception {
        mvc.perform(get("/api/programs")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/register").contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void applicantCannotManageUsersOrPrograms() throws Exception {
        create("alice");
        enable("alice");
        mvc.perform(get("/api/users").with(user("alice"))).andExpect(status().isForbidden());
        mvc.perform(
                post("/api/programs").with(user("alice")).with(csrf()).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void ownerIsolationAndDraftPersistence() throws Exception {
        create("alice");
        enable("alice");
        create("bob");
        enable("bob");
        long program = s.database().queryForObject("SELECT MIN(id) FROM programs", Long.class);
        mvc.perform(post("/api/applications").with(user("alice")).with(csrf()).contentType("application/json")
                .content("{\"program_id\":\"" + program + "\"}")).andExpect(status().isOk());
        long id = s.database().queryForObject("SELECT MIN(id) FROM applications", Long.class);
        mvc.perform(post("/api/applications/" + id).with(user("bob")).with(csrf()).contentType("application/json")
                .content("{\"full_name\":\"Intruder\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/applications/" + id).with(user("alice")).with(csrf()).contentType("application/json")
                .content("{\"full_name\":\"Alice\"}")).andExpect(status().isOk());
        assertTrue(s.database().queryForObject("SELECT details FROM applications WHERE id=?", String.class, id)
                .contains("Alice"));
        String token = s.invite(id, s.account("alice"), "ref@example.test");
        var invitation = s.database().queryForMap("SELECT * FROM invitations");
        assertNotEquals(token, invitation.get("token_hash"));
        assertEquals(AdmissionsService.digest(token), invitation.get("token_hash"));
        assertTrue(((java.sql.Timestamp) invitation.get("expires_at")).toInstant().isAfter(java.time.Instant.now()));
    }

    @Test
    void submittedApplicationCanBeModifiedByOwnerAndAdminUntilDecision() throws Exception {
        create("alice");
        enable("alice");
        long program = s.database().queryForObject("SELECT MIN(id) FROM programs", Long.class);
        s.database().update(
                "INSERT INTO applications(account_id,program_id,status,details) VALUES((SELECT id FROM accounts WHERE username=?),?,'SUBMITTED','{}')",
                "alice", program);
        long id = s.database().queryForObject("SELECT MAX(id) FROM applications", Long.class);
        mvc.perform(post("/api/applications/" + id).with(user("alice")).with(csrf()).contentType("application/json")
                .content("{\"full_name\":\"Alice Updated\"}")).andExpect(status().isOk());
        assertTrue(s.database().queryForObject("SELECT details FROM applications WHERE id=?", String.class, id)
                .contains("Alice Updated"));
        assertEquals("SUBMITTED",
                s.database().queryForObject("SELECT status FROM applications WHERE id=?", String.class, id));
        mvc.perform(post("/api/applications/" + id).with(user("admin")).with(csrf()).contentType("application/json")
                .content("{\"full_name\":\"Admin Updated\"}")).andExpect(status().isOk());
        assertTrue(s.database().queryForObject("SELECT details FROM applications WHERE id=?", String.class, id)
                .contains("Admin Updated"));
        s.database().update("UPDATE applications SET decision='DENY' WHERE id=?", id);
        mvc.perform(post("/api/applications/" + id).with(user("alice")).with(csrf()).contentType("application/json")
                .content("{\"full_name\":\"Too Late\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/applications/" + id).with(user("admin")).with(csrf()).contentType("application/json")
                .content("{\"full_name\":\"Too Late\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void disabledSessionCannotReadRecords() throws Exception {
        create("alice");
        mvc.perform(get("/api/applications").with(user("alice"))).andExpect(status().isForbidden());
    }

    @Test
    void realLoginAndApprovalWorkflow() throws Exception {
        create("alice");
        mvc.perform(post("/login").with(csrf()).param("username", "alice").param("password", "Test-password-403"))
                .andExpect(status().isUnauthorized());
        enable("alice");
        var result = mvc
                .perform(post("/login").with(csrf()).param("username", "alice").param("password", "Test-password-403"))
                .andExpect(status().isNoContent()).andReturn();
        mvc.perform(get("/api/me").session((MockHttpSession) result.getRequest().getSession(false)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.password_hash").doesNotExist());
    }
}
