package edu.arizona.gdas;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:tests;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
    })
@AutoConfigureMockMvc
class AdmissionsTests {
  @Autowired AdmissionsService s;
  @Autowired MockMvc mvc;

  Map<String, String> registration(String name) {
    return Map.of(
        "username",
        name,
        "password",
        "Test-password-403",
        "first_name",
        "Test",
        "last_name",
        "Applicant",
        "email",
        "test@example.test",
        "phone",
        "555-0100",
        "question1",
        "First question?",
        "answer1",
        "answerone",
        "question2",
        "Second question?",
        "answer2",
        "answertwo");
  }

  void create(String name) {
    s.register(registration(name));
  }

  void enable(String name) {
    s.database().update("UPDATE accounts SET approved=TRUE WHERE username=?", name);
  }

  @BeforeEach
  void clean() {
    s.database().update("DELETE FROM reference_letters");
    s.database().update("DELETE FROM documents");
    s.database().update("DELETE FROM education");
    s.database().update("DELETE FROM applicant_references");
    s.database().update("DELETE FROM application_reviewers");
    s.database().update("DELETE FROM program_advisors");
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
    assertThrows(
        Exception.class,
        () ->
            s.recover(
                Map.of(
                    "username",
                    "alice",
                    "answer1",
                    "answerone",
                    "answer2",
                    "wrong",
                    "password",
                    "Changed-password-403")));
    s.recover(
        Map.of(
            "username",
            "alice",
            "answer1",
            "answerone",
            "answer2",
            "answertwo",
            "password",
            "Changed-password-403"));
    assertTrue(
        s.passwordEncoder()
            .matches("Changed-password-403", (String) s.account("alice").get("password_hash")));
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
            post("/api/programs")
                .with(user("alice"))
                .with(csrf())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void ownerIsolationAndDraftPersistence() throws Exception {
    create("alice");
    enable("alice");
    create("bob");
    enable("bob");
    long program = s.database().queryForObject("SELECT MIN(id) FROM programs", Long.class);
    mvc.perform(
            post("/api/applications")
                .with(user("alice"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"program_id\":\"" + program + "\"}"))
        .andExpect(status().isOk());
    long id = s.database().queryForObject("SELECT MIN(id) FROM applications", Long.class);
    String body =
        "{\"version\":0,\"campus\":\"Online\",\"term\":\"Fall"
            + " 2027\",\"details\":{\"full_name\":\"Alice\"},\"education\":[],\"references\":[]}";
    String campus =
        s.database().queryForObject("SELECT campus FROM applications WHERE id=?", String.class, id);
    body = body.replace("Online", campus);
    mvc.perform(
            post("/api/applications/" + id)
                .with(user("bob"))
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/applications/" + id)
                .with(user("alice"))
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk());
    assertTrue(
        s.database()
            .queryForObject("SELECT details FROM applications WHERE id=?", String.class, id)
            .contains("Alice"));
  }

  @Test
  void disabledSessionCannotReadRecords() throws Exception {
    create("alice");
    mvc.perform(get("/api/applications").with(user("alice"))).andExpect(status().isForbidden());
  }

  @Test
  void realLoginAndApprovalWorkflow() throws Exception {
    create("alice");
    mvc.perform(
            post("/login")
                .with(csrf())
                .param("username", "alice")
                .param("password", "Test-password-403"))
        .andExpect(status().isUnauthorized());
    enable("alice");
    var result =
        mvc.perform(
                post("/login")
                    .with(csrf())
                    .param("username", "alice")
                    .param("password", "Test-password-403"))
            .andExpect(status().isNoContent())
            .andReturn();
    mvc.perform(get("/api/me").session((MockHttpSession) result.getRequest().getSession(false)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("alice"))
        .andExpect(jsonPath("$.password_hash").doesNotExist());
  }
}
