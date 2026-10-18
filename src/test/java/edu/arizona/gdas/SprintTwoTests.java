package edu.arizona.gdas;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:sprinttwo;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
    })
@AutoConfigureMockMvc
class SprintTwoTests {
  @Autowired AdmissionsService accounts;
  @Autowired ApplicationService apps;
  @Autowired ProgramService programs;
  @Autowired ReferenceService refs;
  @Autowired FilesService files;
  @Autowired JdbcTemplate db;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  Map<String, Object> alice, bob, advisor, admin;
  long id, programId;

  Map<String, Object> createUser(String username, String role) {
    accounts.register(
        Map.of(
            "username",
            username,
            "password",
            "Test-password-403",
            "first_name",
            username,
            "last_name",
            "Test",
            "email",
            username + "@example.test",
            "phone",
            "555-0100",
            "question1",
            "First question?",
            "answer1",
            "one",
            "question2",
            "Second question?",
            "answer2",
            "two"));
    db.update("UPDATE accounts SET approved=TRUE,role=? WHERE username=?", role, username);
    return accounts.account(username);
  }

  @BeforeEach
  void setup() {
    for (String table :
        List.of(
            "reference_letters",
            "invitations",
            "documents",
            "education",
            "applicant_references",
            "messages",
            "application_reviewers",
            "applications",
            "program_advisors")) db.update("DELETE FROM " + table);
    db.update("DELETE FROM accounts WHERE username<>'admin'");
    alice = createUser("alice", "APPLICANT");
    bob = createUser("bob", "APPLICANT");
    advisor = createUser("advisor", "ADVISOR");
    admin = accounts.account("admin");
    programId = db.queryForObject("SELECT MIN(id) FROM programs", Long.class);
    id =
        ((Number) apps.create(alice, Map.of("program_id", Long.toString(programId))).get("id"))
            .longValue();
  }

  long version() {
    return ((Number) apps.get(id, alice).get("version")).longValue();
  }

  @SuppressWarnings("unchecked")
  Map<String, Object> body(Map<String, Object> app) {
    Map<String, Object> result = new LinkedHashMap<>();
    for (String key : List.of("version", "campus", "term", "education", "references", "details"))
      result.put(key, app.get(key));
    return result;
  }

  Map<String, Object> completeBody() {
    var result = body(apps.get(id, alice));
    Map<String, Object> details = new LinkedHashMap<>();
    for (String key :
        List.of(
            "full_name",
            "mailing_address",
            "citizenship",
            "country_of_birth",
            "residence",
            "phone",
            "ethnicity")) details.put(key, "Test value");
    details.put("ethnicity", "Other");
    details.put("email", "alice@example.test");
    details.put("date_of_birth", "2000-01-01");
    for (String key :
        List.of("military", "tuition", "international", "sponsor", "ta_ra", "funding"))
      details.put(key, "No");
    details.put("statement", "My graduate study goals.");
    var program =
        programs.snapshotData(db.queryForMap("SELECT * FROM applications WHERE id=?", id));
    details.put(
        "supplemental_answers",
        program
            .get("questions")
            .toString()
            .lines()
            .filter(line -> !line.isBlank())
            .map(line -> "My answer")
            .toList());
    result.put("details", details);
    result.put(
        "education",
        List.of(
            Map.of(
                "degree_name",
                "BS Software Engineering",
                "university",
                "Example University",
                "degree_type",
                "Bachelors",
                "credits",
                "120",
                "start_date",
                "2018-08-01",
                "end_date",
                "2022-05-01",
                "gpa",
                "3.5")));
    result.put(
        "references",
        java.util.stream.IntStream.range(1, 4)
            .mapToObj(
                i ->
                    Map.of(
                        "full_name",
                        "Reference " + i,
                        "title",
                        "Professor",
                        "affiliation",
                        "Example University",
                        "email",
                        "reference" + i + "@example.test",
                        "phone",
                        "555-0100"))
            .toList());
    return result;
  }

  MockMultipartFile pdf(String name) {
    return new MockMultipartFile(
        "file",
        name,
        "application/pdf",
        "%PDF-1.4\nExample test fixture\n%%EOF".getBytes(StandardCharsets.UTF_8));
  }

  @SuppressWarnings("unchecked")
  long referenceId() {
    return ((Number)
            ((List<Map<String, Object>>) apps.get(id, alice).get("references")).get(0).get("id"))
        .longValue();
  }

  @SuppressWarnings("unchecked")
  void complete() throws Exception {
    var app = apps.save(id, alice, completeBody());
    long educationId =
        ((Number) ((List<Map<String, Object>>) app.get("education")).get(0).get("id")).longValue();
    apps.upload(id, alice, version(), "TRANSCRIPT", educationId, pdf("transcript.pdf"));
    apps.upload(id, alice, version(), "CV", null, pdf("resume.pdf"));
    apps.payment(id, alice, version());
  }

  @Test
  void completeSubmitAndAmendKeepsOriginalSubmissionDate() throws Exception {
    complete();
    assertTrue(apps.validate(id).isEmpty());
    var submitted = apps.submit(id, alice, version());
    assertEquals("SUBMITTED", submitted.get("status"));
    assertNotNull(submitted.get("submitted_at"));
    var request = body(submitted);
    @SuppressWarnings("unchecked")
    var details = (Map<String, Object>) request.get("details");
    details.put("phone", "555-9999");
    var amended = apps.save(id, alice, request);
    assertEquals(submitted.get("submitted_at"), amended.get("submitted_at"));
    assertEquals("SUBMITTED", amended.get("status"));
    assertTrue(
        db.queryForList("SELECT body FROM messages WHERE application_id=?", id).stream()
            .anyMatch(m -> m.get("body").toString().contains("updated after submission")));
  }

  @Test
  void missingItemsBlockSubmitAndIncompleteAmendmentRollsBack() throws Exception {
    var error =
        assertThrows(
            ApplicationService.ValidationFailure.class, () -> apps.submit(id, alice, version()));
    assertTrue(error.errors().size() > 10);
    mvc.perform(
            post("/api/applications/" + id + "/submit")
                .with(user("alice"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"version\":0}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors").isArray());
    complete();
    apps.submit(id, alice, version());
    var request = body(apps.get(id, alice));
    request.put("references", List.of());
    long before = version();
    assertThrows(ApplicationService.ValidationFailure.class, () -> apps.save(id, alice, request));
    assertEquals(before, version());
    assertEquals(
        3,
        db.queryForObject(
            "SELECT COUNT(*) FROM applicant_references WHERE application_id=?", Integer.class, id));
  }

  @Test
  void staleSaveCannotOverwriteAnotherSave() {
    var request = completeBody();
    apps.save(id, alice, request);
    var ex = assertThrows(ResponseStatusException.class, () -> apps.save(id, alice, request));
    assertEquals(409, ex.getStatusCode().value());
    assertEquals(1, version());
  }

  @Test
  void applicantCannotReadAnotherApplicantsFilesOrLetters() throws Exception {
    complete();
    long documentId =
        db.queryForObject("SELECT MIN(id) FROM documents WHERE application_id=?", Long.class, id);
    mvc.perform(get("/api/applications/" + id + "/documents/" + documentId).with(user("bob")))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/applications/" + id + "/letters").with(user("alice")))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/applications/" + id + "/documents/" + documentId).with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "application/pdf"));
  }

  @Test
  void advisorAccessIsLimitedToAssignedProgramsAndCanCreateOwnProgram() {
    assertThrows(ResponseStatusException.class, () -> apps.get(id, advisor));
    programs.assign(programId, ((Number) advisor.get("id")).longValue(), true, admin);
    assertNotNull(apps.get(id, advisor));
    assertEquals(1, apps.list(advisor).size());
    long other = db.queryForObject("SELECT MAX(id) FROM programs", Long.class);
    var otherApp = apps.create(bob, Map.of("program_id", Long.toString(other)));
    assertThrows(
        ResponseStatusException.class,
        () -> apps.get(((Number) otherApp.get("id")).longValue(), advisor));
    var p = new LinkedHashMap<>(programs.get(other));
    p.remove("id");
    p.put("name", "Advisor-created degree");
    var created = programs.save(advisor, p);
    assertTrue(programs.canManage(advisor, ((Number) created.get("id")).longValue()));
    p.put("id", other);
    assertThrows(ResponseStatusException.class, () -> programs.save(advisor, p));
    apps.save(id, advisor, completeBody());
  }

  @Test
  void programChangesDoNotRewriteExistingApplicationRequirements() {
    var before = programs.snapshotData(db.queryForMap("SELECT * FROM applications WHERE id=?", id));
    var p = programs.get(programId);
    p.put("fee", "250");
    p.put("questions", "New question");
    p.put(
        "offerings",
        List.of(
            Map.of("campus", "Main", "term", "Spring 2028"),
            Map.of("campus", "Online", "term", "Fall 2028")));
    programs.save(admin, p);
    var after = programs.snapshotData(db.queryForMap("SELECT * FROM applications WHERE id=?", id));
    assertEquals(before.get("fee"), after.get("fee"));
    assertEquals(before.get("questions"), after.get("questions"));
    var created =
        apps.create(
            alice,
            Map.of(
                "program_id", Long.toString(programId), "campus", "Main", "term", "Spring 2028"));
    assertEquals("Spring 2028", created.get("term"));
  }

  @Test
  void confidentialLetterIsSingleUseAndOnlyStaffCanDownload() throws Exception {
    apps.save(id, alice, completeBody());
    var credentials = refs.invite(id, referenceId(), alice, version());
    assertFalse(
        db.queryForObject(
                "SELECT token_hash FROM invitations WHERE login_name=?",
                String.class,
                credentials.get("login_name"))
            .equals(credentials.get("authorization_code")));
    var session = new MockHttpSession();
    refs.access(credentials, session);
    refs.submit(session, "A strong confidential recommendation", null);
    assertThrows(
        ResponseStatusException.class, () -> refs.access(credentials, new MockHttpSession()));
    assertThrows(
        ResponseStatusException.class, () -> refs.submit(session, "Second submission", null));
    assertThrows(ResponseStatusException.class, () -> refs.letters(id, alice));
    assertEquals(1, refs.letters(id, admin).size());
    long letterId = ((Number) refs.letters(id, admin).get(0).get("id")).longValue();
    mvc.perform(get("/api/applications/" + id + "/letters/" + letterId).with(user("alice")))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/applications/" + id + "/letters/" + letterId).with(user("admin")))
        .andExpect(status().isOk())
        .andExpect(content().string("A strong confidential recommendation"));
    var application = json.writeValueAsString(apps.get(id, alice));
    assertFalse(application.contains("A strong confidential recommendation"));
    assertFalse(application.contains("token_hash"));
  }

  @Test
  void expiredRevokedAndFinalDecisionInvitationsAreRejected() {
    apps.save(id, alice, completeBody());
    var first = refs.invite(id, referenceId(), alice, version());
    var second = refs.invite(id, referenceId(), alice, version());
    assertThrows(ResponseStatusException.class, () -> refs.access(first, new MockHttpSession()));
    db.update(
        "UPDATE invitations SET expires_at=DATEADD('DAY',-1,CURRENT_TIMESTAMP) WHERE login_name=?",
        second.get("login_name"));
    assertThrows(ResponseStatusException.class, () -> refs.access(second, new MockHttpSession()));
    var third = refs.invite(id, referenceId(), alice, version());
    db.update("UPDATE applications SET decision='DENY' WHERE id=?", id);
    assertThrows(ResponseStatusException.class, () -> refs.access(third, new MockHttpSession()));
    assertThrows(
        ResponseStatusException.class, () -> apps.save(id, alice, body(apps.get(id, alice))));
  }

  @Test
  void expiryIsRecheckedAfterReferenceLogin() throws Exception {
    apps.save(id, alice, completeBody());
    var credentials = refs.invite(id, referenceId(), alice, version());
    var session = new MockHttpSession();
    refs.access(credentials, session);
    db.update(
        "UPDATE invitations SET expires_at=DATEADD('DAY',-1,CURRENT_TIMESTAMP) WHERE login_name=?",
        credentials.get("login_name"));
    assertThrows(ResponseStatusException.class, () -> refs.submit(session, "A letter", null));
    assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM reference_letters", Integer.class));
  }

  @Test
  void referenceCanSubmitPdfViaPublicPortalButCannotReadApplication() throws Exception {
    apps.save(id, alice, completeBody());
    var credentials = refs.invite(id, referenceId(), alice, version());
    var session = new MockHttpSession();
    mvc.perform(
            post("/api/reference/access")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json.writeValueAsString(credentials)))
        .andExpect(status().isOk());
    mvc.perform(
            multipart("/api/reference/letter")
                .file(pdf("reference.pdf"))
                .session(session)
                .with(csrf()))
        .andExpect(status().isOk());
    mvc.perform(get("/api/applications/" + id).session(session))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            multipart("/api/reference/letter")
                .file(pdf("reference.pdf"))
                .session(session)
                .with(csrf()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void uploadValidationAndCrossEducationLinking() throws Exception {
    apps.save(id, alice, completeBody());
    assertThrows(
        ResponseStatusException.class,
        () ->
            files.validate(
                new MockMultipartFile(
                    "file", "bad.pdf", "application/pdf", "<script>bad</script>".getBytes())));
    assertThrows(
        ResponseStatusException.class,
        () -> apps.upload(id, alice, version(), "TRANSCRIPT", 99999L, pdf("a.pdf")));
    mvc.perform(
            multipart("/api/applications/" + id + "/documents")
                .file(pdf("resume.pdf"))
                .param("version", Long.toString(version()))
                .param("category", "CV")
                .with(user("alice"))
                .with(csrf()))
        .andExpect(status().isOk());
    var docx = new java.io.ByteArrayOutputStream();
    try (var zip = new java.util.zip.ZipOutputStream(docx)) {
      for (String name : List.of("[Content_Types].xml", "word/document.xml")) {
        zip.putNextEntry(new java.util.zip.ZipEntry(name));
        zip.write("<xml/>".getBytes());
        zip.closeEntry();
      }
    }
    assertNotNull(
        files.validate(
            new MockMultipartFile(
                "file", "test.docx", "application/octet-stream", docx.toByteArray())));
    assertThrows(
        ResponseStatusException.class,
        () ->
            files.validate(
                new MockMultipartFile(
                    "file", "bad.docx", "application/octet-stream", "not a zip".getBytes())));
    assertThrows(
        ResponseStatusException.class,
        () ->
            files.validate(
                new MockMultipartFile(
                    "file", "huge.pdf", "application/pdf", new byte[10 * 1024 * 1024 + 1])));
  }

  @Test
  void internationalChecklistRequiresProofAndConditionalAnswers() throws Exception {
    var request = completeBody();
    @SuppressWarnings("unchecked")
    var details = (Map<String, Object>) request.get("details");
    details.put("international", "Yes");
    details.put("sponsor", "Yes");
    details.put("funding", "Yes");
    apps.save(id, alice, request);
    var errors = apps.validate(id);
    assertTrue(errors.stream().anyMatch(e -> e.contains("English proficiency")));
    assertTrue(errors.stream().anyMatch(e -> e.contains("sponsor details")));
    assertTrue(errors.stream().anyMatch(e -> e.contains("tuition scholarship")));
  }

  @Test
  void submittedRequiredFilesCannotBeDeletedButCanBeReplaced() throws Exception {
    complete();
    apps.submit(id, alice, version());
    long doc =
        db.queryForObject(
            "SELECT id FROM documents WHERE application_id=? AND category='CV'", Long.class, id);
    assertThrows(
        ResponseStatusException.class, () -> apps.deleteDocument(id, doc, alice, version()));
    apps.upload(id, alice, version(), "CV", null, pdf("new-resume.pdf"));
    assertTrue(apps.validate(id).isEmpty());
    assertEquals(
        1,
        db.queryForObject(
            "SELECT COUNT(*) FROM documents WHERE category='CV' AND application_id=?",
            Integer.class,
            id));
  }

  @Test
  void passwordRecoveryRevokesExistingSession() throws Exception {
    var result =
        mvc.perform(
                post("/login")
                    .with(csrf())
                    .param("username", "alice")
                    .param("password", "Test-password-403"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session = (MockHttpSession) result.getRequest().getSession(false);
    accounts.recover(
        Map.of(
            "username",
            "alice",
            "password",
            "A-new-password-403",
            "answer1",
            "one",
            "answer2",
            "two"));
    assertTrue(session.isInvalid());
  }

  @Test
  void itAndReferenceRolesCannotReadAdmissionsData() {
    var it = createUser("support", "IT");
    var reference = createUser("refuser", "REFERENCE");
    for (var actor : List.of(it, reference)) {
      assertThrows(ResponseStatusException.class, () -> apps.get(id, actor));
      assertThrows(ResponseStatusException.class, () -> apps.list(actor));
    }
  }

  @Test
  void assignedReviewerCanReadButCannotEdit() throws Exception {
    complete();
    var reviewer = createUser("reviewer", "REVIEWER");
    assertThrows(ResponseStatusException.class, () -> apps.get(id, reviewer));
    db.update(
        "INSERT INTO application_reviewers(application_id,account_id) VALUES(?,?)",
        id,
        reviewer.get("id"));
    assertFalse((Boolean) apps.get(id, reviewer).get("can_edit"));
    assertThrows(
        ResponseStatusException.class, () -> apps.save(id, reviewer, body(apps.get(id, reviewer))));
    assertThrows(ResponseStatusException.class, () -> apps.payment(id, reviewer, version()));
  }

  @Test
  void applicantRequestDoesNotExposeRefereeCredentials() throws Exception {
    apps.save(id, alice, completeBody());
    mvc.perform(
            post("/api/applications/" + id + "/invitations")
                .with(user("alice"))
                .with(csrf())
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        Map.of("version", version(), "reference_id", referenceId()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authorization_code").doesNotExist())
        .andExpect(jsonPath("$.login_name").doesNotExist());
    mvc.perform(
            post("/api/applications/" + id + "/invitation-preview")
                .with(user("alice"))
                .with(csrf()))
        .andExpect(status().isForbidden());
    var previews = refs.preview(id, admin);
    assertEquals(1, previews.size());
    assertNotNull(previews.get(0).get("authorization_code"));
    assertTrue(refs.preview(id, admin).isEmpty());
  }
}
