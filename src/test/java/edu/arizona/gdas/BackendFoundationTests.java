package edu.arizona.gdas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.io.*;
import java.time.*;
import java.util.zip.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.*;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties = {"GDAS_ADMIN_PASSWORD=Test-bootstrap-password", "spring.datasource.url=jdbc:h2:mem:foundation;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class BackendFoundationTests {
    @Autowired AdmissionsService accounts;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    long application, otherApplication, program, otherProgram;

    @BeforeEach void setup() {
        var db = accounts.database();
        for (String table : List.of("education_transcripts","registrar_notifications","admitted_students","decision_letters","staff_messages","notification_outbox","application_payments","support_tickets","application_documents", "recommendation_letter_attachments", "invitation_deliveries", "recommendation_invitation_details", "application_requests", "application_reviews", "recommendation_letters", "application_reviewers", "program_advisors", "invitations", "messages", "applications", "account_reviews")) db.update("DELETE FROM " + table);
        db.update("DELETE FROM accounts WHERE username<>'admin'");
        for (String name : List.of("alice", "bob", "advisor", "reviewer", "support", "reference")) {
            accounts.register(Map.of("username", name, "password", "Test-password-403", "first_name", "Test", "last_name", "Person", "email", name + "@example.test", "phone", "555-0100", "question1", "One?", "answer1", "one", "question2", "Two?", "answer2", "two"));
            db.update("UPDATE accounts SET approved=TRUE WHERE username=?", name);
        }
        for (var entry : Map.of("advisor", "ADVISOR", "reviewer", "REVIEWER", "support", "IT", "reference", "REFERENCE").entrySet()) db.update("UPDATE accounts SET role=? WHERE username=?", entry.getValue(), entry.getKey());
        var programs = db.queryForList("SELECT id FROM programs ORDER BY id", Long.class);
        program = programs.get(0); otherProgram = programs.get(1);
        db.update("UPDATE programs SET tuition_resident=NULL,tuition_nonresident=NULL,other_requirements='',question_definitions='[]',required_documents='[]',deadline=?", java.sql.Date.valueOf(LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(10)));
        application = create("alice", program); otherApplication = create("bob", otherProgram);
        db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)", program, account("advisor"));
        db.update("INSERT INTO application_reviewers(application_id,account_id) VALUES(?,?)", application, account("reviewer"));
    }
    long account(String name) { return ((Number) accounts.account(name).get("id")).longValue(); }
    long create(String name, long programId) {
        accounts.database().update("INSERT INTO applications(account_id,program_id) VALUES(?,?)", account(name), programId);
        return accounts.database().queryForObject("SELECT MAX(id) FROM applications", Long.class);
    }
    String docs(long id) { return "/api/applications/" + id + "/documents"; }
    String requirements(long id) { return "/api/programs/" + id + "/requirements"; }
    ResultActions write(String name, String path, Object body) throws Exception {
        return mvc.perform(post(path).with(user(name)).with(csrf()).contentType("application/json").content(json.writeValueAsString(body)));
    }
    ResultActions configure(String name, long id, Object body) throws Exception {
        return mvc.perform(put(requirements(id)).with(user(name)).with(csrf()).contentType("application/json").content(json.writeValueAsString(body)));
    }
    ResultActions read(String name, String path) throws Exception { return mvc.perform(get(path).with(user(name))); }
    ResultActions upload(String name, long id, String type, MockMultipartFile file, Long replaceId) throws Exception {
        var request = multipart(docs(id)).file(file).param("document_type", type).with(user(name)).with(csrf());
        if (replaceId != null) request.param("replace_id", replaceId.toString());
        return mvc.perform(request);
    }
    long upload(String type) throws Exception {
        return json.readTree(upload("alice", application, type, BackendFixtures.pdf(type + ".pdf"), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    ResultActions submit(Map<String, Object> fields) throws Exception { return write("alice", "/api/applications/" + application + "/submit", fields); }

    @Test void tuitionAndQuestionContractsRoundTripAndEnforceProgramScope() throws Exception {
        Map<String, Object> body = Map.of("tuition_resident", "523.45", "tuition_nonresident", "1200.00", "other_requirements", "Portfolio required", "question_definitions", List.of(Map.of("id", "goals", "label", "Goals", "type", "TEXT", "required", true, "max_length", 100)), "required_documents", List.of("ESSAY"));
        configure("advisor", program, body).andExpect(status().isOk()).andExpect(jsonPath("$.tuition_resident").value(523.45)).andExpect(jsonPath("$.question_definitions[0].id").value("goals"));
        read("alice", requirements(program)).andExpect(jsonPath("$.required_documents[0]").value("ESSAY"));
        assertEquals(90, accounts.database().queryForObject("SELECT fee FROM programs WHERE id=?", java.math.BigDecimal.class, program).intValue());
        for (String name : List.of("alice", "reviewer", "support", "reference")) configure(name, program, body).andExpect(status().isForbidden());
        configure("advisor", otherProgram, body).andExpect(status().isForbidden());
        read("advisor", requirements(otherProgram)).andExpect(status().isOk());
        configure("admin", program, Map.of("other_requirements", "Changed only this field")).andExpect(jsonPath("$.tuition_nonresident").value(1200));
        read("alice", "/api/applications/" + application).andExpect(jsonPath("$.tuition_resident").value(523.45));
    }

    @Test void invalidRequirementsRollBackWithoutTruncatingOrClearingExistingData() throws Exception {
        configure("admin", program, Map.of("tuition_resident", "500.00")).andExpect(status().isOk());
        for (Object input : List.of(Map.of("tuition_resident", "-1"), Map.of("tuition_resident", "0.001"), Map.of("tuition_nonresident", "100000000"), Map.of("tuition_resident", "NaN"), Map.of("required_documents", List.of("PRIVATE_LETTER")), Map.of("required_documents", List.of("RESUME", "RESUME")), Map.of("question_definitions", List.of(Map.of("id", "x", "label", "X", "required", true))), Map.of("question_definitions", List.of(Map.of("id", "x", "label", "X", "type", "CHOICE", "required", true, "options", List.of()))), Map.of("unknown", "value"))) configure("admin", program, input).andExpect(status().isBadRequest());
        read("alice", requirements(program)).andExpect(jsonPath("$.tuition_resident").value(500)).andExpect(jsonPath("$.question_definitions").isEmpty());
    }

    @Test void documentBytesMetadataAndPermissionsAreApplicationScoped() throws Exception {
        long id = upload("TRANSCRIPT");
        for (String name : List.of("alice", "admin", "advisor", "reviewer")) {
            String metadata = read(name, docs(application)).andExpect(status().isOk()).andExpect(jsonPath("$[0].document_type").value("TRANSCRIPT")).andExpect(jsonPath("$[0].file_data").doesNotExist()).andReturn().getResponse().getContentAsString();
            assertFalse(metadata.contains("course fixture"));
            var response = read(name, docs(application) + "/" + id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store")).andExpect(header().string("X-Content-Type-Options", "nosniff")).andReturn().getResponse();
            assertArrayEquals(BackendFixtures.pdf("x.pdf").getBytes(), response.getContentAsByteArray());
            assertTrue(response.getHeader("Content-Disposition").startsWith("attachment;"));
        }
        for (String name : List.of("bob", "support", "reference")) {
            read(name, docs(application)).andExpect(status().isForbidden()); read(name, docs(application) + "/" + id).andExpect(status().isForbidden());
        }
        read("admin", docs(otherApplication) + "/" + id).andExpect(status().isNotFound());
        accounts.database().update("DELETE FROM application_reviewers WHERE account_id=?", account("reviewer"));
        read("reviewer", docs(application) + "/" + id).andExpect(status().isForbidden());
        accounts.database().update("DELETE FROM program_advisors WHERE account_id=?", account("advisor"));
        read("advisor", docs(application) + "/" + id).andExpect(status().isForbidden());
    }

    @Test void documentMutationsRespectOwnershipCsrfFinalDecisionAndSafeReplacement() throws Exception {
        long id = upload("RESUME");
        for (String name : List.of("bob", "reviewer", "reference", "support")) upload(name, application, "RESUME", BackendFixtures.pdf("x.pdf"), id).andExpect(status().isForbidden());
        upload("alice", application, "RESUME", new MockMultipartFile("file", "bad.pdf", "application/pdf", "bad".getBytes()), id).andExpect(status().isBadRequest());
        read("alice", docs(application) + "/" + id).andExpect(status().isOk());
        upload("alice", application, "RESUME", BackendFixtures.pdf("good.pdf"), id).andExpect(status().isOk());
        read("alice", docs(application) + "/" + id).andExpect(status().isNotFound());
        read("alice", docs(application)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(multipart(docs(application)).file(BackendFixtures.pdf("x.pdf")).param("document_type", "ESSAY").with(user("alice"))).andExpect(status().isForbidden());
        mvc.perform(multipart(docs(application)).file(BackendFixtures.pdf("x.pdf")).param("document_type", "ESSAY").with(csrf())).andExpect(status().isUnauthorized());
        long retained = upload("ESSAY");
        accounts.database().update("UPDATE applications SET status='SUBMITTED' WHERE id=?", application);
        mvc.perform(delete(docs(application) + "/" + retained).with(user("alice")).with(csrf())).andExpect(status().isOk());
        long finalFile = upload("ESSAY");
        accounts.database().update("UPDATE applications SET decision='ADMIT' WHERE id=?", application);
        mvc.perform(delete(docs(application) + "/" + finalFile).with(user("admin")).with(csrf())).andExpect(status().isBadRequest());
        upload("admin", application, "ESSAY", BackendFixtures.pdf("x.pdf"), null).andExpect(status().isBadRequest());
        read("alice", docs(application) + "/" + finalFile).andExpect(status().isOk());
    }

    @Test void crossApplicationReplacementCannotDeleteAnotherApplicantsDocument() throws Exception {
        long id = upload("TRANSCRIPT");
        upload("bob", otherApplication, "TRANSCRIPT", BackendFixtures.pdf("x.pdf"), id).andExpect(status().isNotFound());
        read("alice", docs(application) + "/" + id).andExpect(status().isOk());
        read("bob", docs(otherApplication)).andExpect(jsonPath("$").isEmpty());
    }

    @Test void uploadRejectsDisguisedEmptyOversizedAndUnsupportedFiles() throws Exception {
        for (MockMultipartFile file : List.of(new MockMultipartFile("file", "x.pdf", "application/pdf", new byte[0]), new MockMultipartFile("file", "x.pdf", "text/html", "%PDF-1.7".getBytes()), new MockMultipartFile("file", "x.exe", "application/pdf", "%PDF-1.7".getBytes()), new MockMultipartFile("file", "x.docx", "application/octet-stream", new byte[]{'P','K',3,4}), new MockMultipartFile("file", "x.doc", "application/msword", new byte[]{(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,0,0,0,0}), new MockMultipartFile("file", "x.pdf", "application/pdf", new byte[10*1024*1024+1]))) upload("alice", application, "TRANSCRIPT", file, null).andExpect(status().isBadRequest());
        upload("alice", application, "RECOMMENDATION", BackendFixtures.pdf("x.pdf"), null).andExpect(status().isBadRequest());
        read("alice", docs(application)).andExpect(jsonPath("$").isEmpty());
    }

    @Test void wordDocumentsAreAcceptedAndFilenamesAreSanitized() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String entry : List.of("[Content_Types].xml", "word/document.xml")) { zip.putNextEntry(new ZipEntry(entry)); zip.write("<document/>".getBytes()); zip.closeEntry(); }
        }
        upload("alice", application, "ESSAY", new MockMultipartFile("file", "C:\\fakepath\\essay.docx", "application/octet-stream", bytes.toByteArray()), null).andExpect(status().isOk()).andExpect(jsonPath("$.file_name").value("essay.docx"));
        upload("alice", application, "RESUME", new MockMultipartFile("file", "../resume.doc", "application/msword", new byte[]{(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1}), null).andExpect(status().isOk()).andExpect(jsonPath("$.file_name").value("resume.doc"));
    }

    @Test void partialDraftSavesPreserveStructuredRecordsAndLegacyText() throws Exception {
        var fields = BackendFixtures.completeApplication();
        fields.put("education_history", "Older legacy education note"); fields.put("references", "Legacy reference text");
        write("alice", "/api/applications/" + application, fields).andExpect(status().isOk());
        write("alice", "/api/applications/" + application, Map.of("full_name", "Updated name")).andExpect(status().isOk());
        String details = json.readTree(read("alice", "/api/applications/" + application).andReturn().getResponse().getContentAsString()).get("details").asText();
        var stored = json.readTree(details);
        assertEquals("Updated name", stored.get("full_name").asText()); assertEquals(3, stored.get("reference_contacts").size()); assertEquals("Older legacy education note", stored.get("education_history").asText());
        write("alice", "/api/applications/" + application, Map.of("date_of_birth", "unfinished")).andExpect(status().isOk());
        submit(Map.of()).andExpect(status().isBadRequest());
        assertEquals("IN_PROCESS", accounts.database().queryForObject("SELECT status FROM applications WHERE id=?", String.class, application));
    }

    @Test void structuredEducationAndReferenceListsRoundTripAndSubmitWithoutCompletedLetters() throws Exception {
        var fields = BackendFixtures.completeApplication();
        var education = new ArrayList<Object>((List<?>) fields.get("education")); education.add(Map.of("degree", "MS", "university", "Other University", "degree_type", "Masters", "credits", 30, "degree_start", "2026-08-01", "degree_received", "2028-05-01", "gpa", "4.0")); fields.put("education", education);
        BackendFixtures.supportingDocuments(mvc, "alice", application);
        write("alice","/api/applications/"+application,fields).andExpect(status().isOk());
        submit(fields).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field_errors[0].field").value("education.0.transcript"));
        long transcript=accounts.database().queryForObject("SELECT id FROM application_documents WHERE application_id=? AND document_type='TRANSCRIPT'",Long.class,application);
        for(int i=0;i<2;i++)write("alice","/api/applications/"+application+"/transcripts",Map.of("education_index",String.valueOf(i),"document_id",String.valueOf(transcript))).andExpect(status().isOk());
        submit(fields).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        assertEquals(0, accounts.database().queryForObject("SELECT COUNT(*) FROM recommendation_letters", Integer.class));
        assertEquals(2, json.readTree(accounts.database().queryForObject("SELECT details FROM applications WHERE id=?", String.class, application)).get("education").size());
        write("alice", "/api/applications/" + application, Map.of("statement", "Updated before final decision")).andExpect(status().isOk());
        accounts.database().update("UPDATE applications SET decision='DENY' WHERE id=?", application);
        write("alice", "/api/applications/" + application, Map.of("statement", "Too late")).andExpect(status().isBadRequest());
    }

    @Test void missingRequiredDataReturnsFieldErrorsAndNeverPartiallySubmits() throws Exception {
        var response = submit(Map.of("full_name", "Alice")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field_errors").isArray()).andReturn().getResponse().getContentAsString();
        assertTrue(response.contains("reference_contacts")); assertTrue(response.contains("documents.TRANSCRIPT"));
        assertEquals("{}", accounts.database().queryForObject("SELECT details FROM applications WHERE id=?", String.class, application));
        assertNull(accounts.database().queryForObject("SELECT submitted_at FROM applications WHERE id=?", java.sql.Timestamp.class, application));
        assertEquals(0, accounts.database().queryForObject("SELECT COUNT(*) FROM messages", Integer.class));
    }

    @Test void conditionalQuestionsValidateTypesRangesOptionsAndRequiredness() throws Exception {
        configure("admin", program, Map.of("question_definitions", List.of(
            Map.of("id", "hours", "label", "Hours", "type", "NUMBER", "required", true, "min", 0, "max", 10),
            Map.of("id", "track", "label", "Track", "type", "CHOICE", "required", true, "options", List.of("A", "B")),
            Map.of("id", "research", "label", "Research", "type", "BOOLEAN", "required", true),
            Map.of("id", "funding", "label", "Funding", "type", "TEXT", "required", true, "max_length", 20, "when", Map.of("field", "requires_funding", "equals", true)))))
            .andExpect(status().isOk());
        var fields = BackendFixtures.completeApplication(); BackendFixtures.supportingDocuments(mvc, "alice", application);
        fields.put("answers", Map.of("hours", 11, "track", "C", "research", "yes", "unknown", "x"));
        String errors = submit(fields).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        for (String field : List.of("answers.hours", "answers.track", "answers.research", "answers.unknown")) assertTrue(errors.contains(field));
        fields.put("answers", Map.of("hours", 0, "track", "A", "research", false));
        submit(fields).andExpect(status().isOk());
    }

    @Test void internationalSponsorExperienceAndFundingRulesAreConditional() throws Exception {
        var fields = BackendFixtures.completeApplication(); BackendFixtures.supportingDocuments(mvc, "alice", application);
        fields.putAll(Map.of("international", true, "has_sponsor", true, "has_ta_ra", true, "requires_funding", true));
        String errors = submit(fields).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        for (String field : List.of("sponsor_name", "sponsor_contact", "ta_ra_details", "tuition_scholarship_sufficient", "english_test_date", "english_score", "documents.ENGLISH_TEST")) assertTrue(errors.contains(field), field);
        fields.putAll(Map.of("sponsor_name", "Professor A", "sponsor_contact", "professor@example.test", "ta_ra_details", "TA at University A", "tuition_scholarship_sufficient", false, "english_test_date", "2026-05", "english_score", 100));
        upload("ENGLISH_TEST");
        submit(fields).andExpect(status().isOk());
    }

    @Test void invalidDatesNumbersAndDuplicateReferencesAreRejected() throws Exception {
        var fields = BackendFixtures.completeApplication();
        fields.put("date_of_birth", "2999-01-01"); fields.put("education", List.of(Map.of("degree", "BS", "university", "UA", "degree_type", "Bachelors", "degree_start", "2026-02-30", "degree_received", "not-a-date", "credits", -1, "gpa", "NaN")));
        fields.put("reference_contacts", List.of(BackendFixtures.reference("one"), BackendFixtures.reference("one"), Map.of("name", "Third", "email", "bad")));
        String errors = submit(fields).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        for (String field : List.of("date_of_birth", "education.0.degree_start", "education.0.degree_received", "education.0.credits", "education.0.gpa", "reference_contacts.1.email", "reference_contacts.2.title")) assertTrue(errors.contains(field), field);
    }

    @Test void activeConditionalQuestionAndExtraProgramDocumentAreEnforced() throws Exception {
        configure("admin", program, Map.of("required_documents", List.of("ESSAY"), "question_definitions", List.of(Map.of("id", "funding", "label", "Funding", "type", "TEXT", "required", true, "when", Map.of("field", "requires_funding", "equals", true))))).andExpect(status().isOk());
        var fields = BackendFixtures.completeApplication(); fields.put("requires_funding", true); fields.put("tuition_scholarship_sufficient", true);
        BackendFixtures.supportingDocuments(mvc, "alice", application);
        String errors = submit(fields).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertTrue(errors.contains("answers.funding")); assertTrue(errors.contains("documents.ESSAY"));
        fields.put("answers", Map.of("funding", "Scholarship")); upload("ESSAY");
        submit(fields).andExpect(status().isOk());
    }

    @Test void credentialRecoveryRevokesAllExistingSessionsAndNewPasswordWorks() throws Exception {
        MockHttpSession first = login("alice", "Test-password-403"), second = login("alice", "Test-password-403");
        mvc.perform(get("/api/me").session(first)).andExpect(status().isOk());
        mvc.perform(post("/api/recover").with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("username", "alice", "answer1", "one", "answer2", "two", "password", "Changed-password-403")))).andExpect(status().isOk());
        for (MockHttpSession session : List.of(first, second)) { mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized()); assertTrue(session.isInvalid()); }
        mvc.perform(get("/api/me").session(login("alice", "Changed-password-403"))).andExpect(status().isOk());
        mvc.perform(post("/login").with(csrf()).param("username", "alice").param("password", "Test-password-403")).andExpect(status().isUnauthorized());
    }
    MockHttpSession login(String name, String password) throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").with(csrf()).param("username", name).param("password", password)).andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    }

    @Test void selfPasswordChangeRequiresOldPasswordAndRevokesCurrentAndOtherSessions() throws Exception {
        var first = login("alice", "Test-password-403"); var second = login("alice", "Test-password-403");
        mvc.perform(post("/api/me/password").session(first).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("current_password", "wrong", "password", "Changed-password-403")))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/me").session(second)).andExpect(status().isOk());
        mvc.perform(post("/api/me/password").session(first).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("current_password", "Test-password-403", "password", "Changed-password-403")))).andExpect(status().isOk());
        mvc.perform(get("/api/programs").session(first)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/programs").session(second)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(login("alice", "Changed-password-403"))).andExpect(status().isOk());
    }

    @Test void administratorPasswordResetAlsoRevokesExistingSessions() throws Exception {
        var session = login("alice", "Test-password-403");
        write("admin", "/api/users/" + account("alice"), Map.of("role", "STUDENT", "approved", "true", "first_name", "Alice", "last_name", "Applicant", "email", "alice@example.test", "phone", "555-0100", "password", "Admin-changed-403")).andExpect(status().isOk());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(login("alice", "Admin-changed-403"))).andExpect(status().isOk());
    }

    @Test void internationalGpaScaleAndCompleteLegacyEducationAreSupported() throws Exception {
        var fields = BackendFixtures.completeApplication();
        fields.remove("education");
        fields.putAll(Map.of("degree", "BS", "university", "International University", "degree_type", "Bachelors", "credits", "120", "degree_start", "2022-08-01", "degree_received", "2026-05-01", "gpa", "8.5", "gpa_scale", 10));
        BackendFixtures.supportingDocuments(mvc, "alice", application);
        submit(fields).andExpect(status().isOk());
    }

    @Test void chronologyScaleAndPayloadShapeLimitsCannotBeBypassed() throws Exception {
        var fields = BackendFixtures.completeApplication();
        fields.put("education", List.of(Map.of("degree", "BS", "university", "UA", "degree_type", "Bachelors", "credits", 120, "degree_start", "2026-08-01", "degree_received", "2025-05-01", "gpa", 3, "gpa_scale", 0)));
        String response = submit(fields).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertTrue(response.contains("education.0.degree_received")); assertTrue(response.contains("education.0.gpa_scale"));
        write("alice", "/api/applications/" + application, Map.of("statement", "x".repeat(4001))).andExpect(status().isBadRequest());
        Map<String, Object> large = new LinkedHashMap<>(); for (int i = 0; i < 81; i++) large.put("field_" + i, "x");
        write("alice", "/api/applications/" + application, large).andExpect(status().isBadRequest());
        write("alice", "/api/applications/" + application, Map.of("nested", Map.of("a", Map.of("b", Map.of("c", Map.of("d", Map.of("e", Map.of("f", "too deep")))))))).andExpect(status().isBadRequest());
        assertEquals("{}", accounts.database().queryForObject("SELECT details FROM applications WHERE id=?", String.class, application));
    }
}

