package edu.arizona.gdas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "GDAS_ADMIN_PASSWORD=Test-bootstrap-password",
    "spring.datasource.url=jdbc:h2:mem:scholarships;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class ScholarshipTests {
    @Autowired AdmissionsService accounts;
    @Autowired SeedData seedData;
    @Autowired ScholarshipCommunicationService communications;
    @Autowired PlatformTransactionManager tx;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    final LocalDate today = LocalDate.now(ZoneId.of("America/Phoenix"));

    @BeforeEach
    void setup() {
        for (String table : List.of(
            "scholarship_sponsor_communications", "prospective_sponsors",
            "scholarship_applications", "scholarships", "education_transcripts",
            "registrar_notifications", "admitted_students", "decision_letters",
            "staff_messages", "notification_outbox", "application_payments",
            "support_tickets", "application_documents", "invitation_deliveries",
            "recommendation_invitation_details", "application_requests", "application_reviews",
            "recommendation_letters", "application_reviewers", "program_advisors",
            "invitations", "messages", "applications", "account_reviews"
        )) {
            db.update("DELETE FROM " + table);
        }
        db.update("DELETE FROM accounts WHERE username<>'admin'");
        for (var entry : Map.of(
            "alice", "STUDENT",
            "bob", "APPLICANT",
            "advisor", "ADVISOR",
            "reviewer", "REVIEWER",
            "support", "IT",
            "sponsor", "SPONSOR",
            "donor", "DONOR"
        ).entrySet()) {
            accounts.register(Map.of(
                "username", entry.getKey(),
                "password", "Scholarship-test-403",
                "first_name", entry.getKey(),
                "last_name", "Tester",
                "email", entry.getKey() + "@example.test",
                "phone", "555-0100",
                "question1", "First?",
                "answer1", "one",
                "question2", "Second?",
                "answer2", "two"
            ));
            db.update("UPDATE accounts SET approved=TRUE,role=? WHERE username=?", entry.getValue(), entry.getKey());
        }
    }

    long id(String name) {
        return ((Number) accounts.account(name).get("id")).longValue();
    }

    ResultActions read(String user, String path) throws Exception {
        return mvc.perform(get(path).with(user(user)));
    }

    ResultActions postJson(String user, String path, Object body) throws Exception {
        return mvc.perform(post(path).with(user(user)).with(csrf())
            .contentType("application/json").content(json.writeValueAsString(body)));
    }

    ResultActions putJson(String user, String path, Object body) throws Exception {
        return mvc.perform(put(path).with(user(user)).with(csrf())
            .contentType("application/json").content(json.writeValueAsString(body)));
    }

    Map<String, Object> validScholarship(String name, int year, String amount) {
        var m = new LinkedHashMap<String, Object>();
        m.put("name", name);
        m.put("college", "Engineering");
        m.put("description", "Supports undergraduate and graduate engineering students.");
        m.put("selection_requirements", "Minimum 3.2 GPA and demonstrated engineering leadership.");
        m.put("contact_name", "Dr. Ada Sponsor");
        m.put("contact_info", "ada.sponsor@example.test / 520-555-0199");
        m.put("amount", amount);
        m.put("disbursement_requirements", "Split evenly across Fall and Spring semesters upon full-time enrollment.");
        m.put("frequency", "ANNUAL");
        m.put("comments", "Priority for aerospace and systems tracks.");
        m.put("award_year", year);
        m.put("max_awards", 1);
        m.put("deadline", today.plusDays(30).toString());
        return m;
    }

    long createScholarship(String actor, String name, int year, String amount) throws Exception {
        String body = postJson(actor, "/api/scholarships", validScholarship(name, year, amount))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    @Test
    void donorAndSponsorCreationPersistsAllRequiredFieldsAndEnforcesRolePrivacy() throws Exception {
        // Admin can assign SPONSOR/DONOR roles; IT cannot.
        var promote = Map.of(
            "role", "SPONSOR", "approved", "true",
            "first_name", "Alice", "last_name", "Tester",
            "email", "alice@example.test", "phone", "555-0100"
        );
        postJson("support", "/api/users/" + id("alice"), promote).andExpect(status().isForbidden());
        postJson("admin", "/api/users/" + id("bob"), promote).andExpect(status().isOk());
        assertEquals("SPONSOR", accounts.account("bob").get("role"));

        long sponsorId = createScholarship("sponsor", "Wildcat Aerospace Fellowship", 2027, "5000.00");
        long donorId = createScholarship("donor", "Desert Robotics Grant", 2026, "2500.50");

        read("alice", "/api/scholarships/" + sponsorId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Wildcat Aerospace Fellowship"))
            .andExpect(jsonPath("$.selection_requirements").value("Minimum 3.2 GPA and demonstrated engineering leadership."))
            .andExpect(jsonPath("$.contact_name").value("Dr. Ada Sponsor"))
            .andExpect(jsonPath("$.contact_info").value("ada.sponsor@example.test / 520-555-0199"))
            .andExpect(jsonPath("$.amount").value(5000.0))
            .andExpect(jsonPath("$.disbursement_requirements").value("Split evenly across Fall and Spring semesters upon full-time enrollment."))
            .andExpect(jsonPath("$.frequency").value("ANNUAL"))
            .andExpect(jsonPath("$.comments").value("Priority for aerospace and systems tracks."))
            .andExpect(jsonPath("$.award_year").value(2027));

        // Validation rejects negative/malformed amounts, unknown frequencies, and missing fields.
        var badAmount = validScholarship("Bad", 2027, "-10.00");
        postJson("sponsor", "/api/scholarships", badAmount).andExpect(status().isBadRequest());
        var badScale = validScholarship("Bad Scale", 2027, "10.001");
        postJson("sponsor", "/api/scholarships", badScale).andExpect(status().isBadRequest());
        var badFreq = validScholarship("Bad Freq", 2027, "1000");
        badFreq.put("frequency", "WEEKLY");
        postJson("sponsor", "/api/scholarships", badFreq).andExpect(status().isBadRequest());
        var missingDisbursement = validScholarship("Missing", 2027, "1000");
        missingDisbursement.remove("disbursement_requirements");
        postJson("sponsor", "/api/scholarships", missingDisbursement).andExpect(status().isBadRequest());

        // Non-creators cannot create/update; sponsors only edit their own scholarships and cannot see student PII.
        for (String role : List.of("alice", "reviewer", "support")) {
            postJson(role, "/api/scholarships", validScholarship("Denied", 2027, "100")).andExpect(status().isForbidden());
        }
        putJson("sponsor", "/api/scholarships/" + donorId, Map.of("name", "Hijacked")).andExpect(status().isForbidden());
        putJson("sponsor", "/api/scholarships/" + sponsorId, Map.of("comments", "Updated sponsor note"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.comments").value("Updated sponsor note"));
        putJson("sponsor", "/api/scholarships/" + sponsorId + "/form", Map.of("custom_instructions", "Not allowed"))
            .andExpect(status().isForbidden());
        for (String privateRoute : List.of("/api/applications", "/api/users", "/api/reports", "/api/scholarships/" + sponsorId + "/applications")) {
            read("sponsor", privateRoute).andExpect(status().isForbidden());
            read("donor", privateRoute).andExpect(status().isForbidden());
        }
    }

    @Test
    void collegeOfEngineeringCustomizesOnlineFormsAndEnforcesValidationAndAnnualCapacity() throws Exception {
        long scholarshipId = createScholarship("donor", "Engineering Merit Award", 2027, "3000.00");

        Map<String, Object> formConfig = Map.of(
            "custom_instructions", "Complete all Engineering Merit Award supplemental prompts.",
            "required_documents", List.of("ESSAY"),
            "question_definitions", List.of(
                Map.of("id", "track", "label", "Engineering Track", "type", "CHOICE", "required", true, "options", List.of("Software", "Systems")),
                Map.of("id", "need_summary", "label", "Financial Need Statement", "type", "TEXT", "required", true, "max_length", 500, "when", Map.of("field", "requires_funding", "equals", true)),
                Map.of("id", "credits", "label", "Planned Credits", "type", "NUMBER", "required", false, "min", 6, "max", 24)
            )
        );
        putJson("advisor", "/api/scholarships/" + scholarshipId + "/form", formConfig)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.question_definitions.length()").value(3))
            .andExpect(jsonPath("$.required_documents[0]").value("ESSAY"));

        // Invalid form configuration is rejected.
        putJson("advisor", "/api/scholarships/" + scholarshipId + "/form", Map.of("required_documents", List.of("UNKNOWN")))
            .andExpect(status().isBadRequest());

        // Student starts and deduplicates online application draft.
        String applyResp = postJson("alice", "/api/scholarships/" + scholarshipId + "/apply", Map.of())
            .andExpect(status().isOk()).andExpect(jsonPath("$.existing").value(false))
            .andReturn().getResponse().getContentAsString();
        long aliceAppId = json.readTree(applyResp).get("id").asLong();
        postJson("alice", "/api/scholarships/" + scholarshipId + "/apply", Map.of())
            .andExpect(status().isOk()).andExpect(jsonPath("$.existing").value(true)).andExpect(jsonPath("$.id").value(aliceAppId));

        // Bob cannot access Alice's draft.
        read("bob", "/api/scholarship-applications/" + aliceAppId).andExpect(status().isForbidden());
        postJson("bob", "/api/scholarship-applications/" + aliceAppId, Map.of("full_name", "Intruder")).andExpect(status().isForbidden());

        // Incomplete submission returns field errors (missing core fields, conditional question, required document).
        var incomplete = new LinkedHashMap<String, Object>();
        incomplete.put("full_name", "Alice Applicant");
        incomplete.put("email", "alice@example.test");
        incomplete.put("major", "Software Engineering");
        incomplete.put("gpa", 3.9);
        incomplete.put("requires_funding", true);
        incomplete.put("statement", "Engineering goals");
        incomplete.put("answers", Map.of("track", "Software"));
        String errorBody = postJson("alice", "/api/scholarship-applications/" + aliceAppId + "/submit", incomplete)
            .andExpect(status().isBadRequest())
            .andReturn().getResponse().getContentAsString();
        assertTrue(errorBody.contains("answers.need_summary"));
        assertTrue(errorBody.contains("documents.ESSAY"));

        // Complete submission succeeds.
        incomplete.put("answers", Map.of("track", "Software", "need_summary", "Supporting tuition costs", "credits", 12));
        incomplete.put("documents", Map.of("ESSAY", "Essay attached: Leadership in Engineering"));
        postJson("alice", "/api/scholarship-applications/" + aliceAppId + "/submit", incomplete)
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        postJson("alice", "/api/scholarship-applications/" + aliceAppId + "/submit", incomplete)
            .andExpect(status().isBadRequest());

        // Bob submits a second application.
        long bobAppId = json.readTree(postJson("bob", "/api/scholarships/" + scholarshipId + "/apply", Map.of())
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        incomplete.put("full_name", "Bob Applicant");
        incomplete.put("email", "bob@example.test");
        postJson("bob", "/api/scholarship-applications/" + bobAppId + "/submit", incomplete).andExpect(status().isOk());

        // Staff awards Alice (1/1 slots filled); Bob cannot be awarded due to annual max_awards=1.
        postJson("advisor", "/api/scholarship-applications/" + aliceAppId + "/decision", Map.of("decision", "AWARDED"))
            .andExpect(status().isOk());
        postJson("advisor", "/api/scholarship-applications/" + bobAppId + "/decision", Map.of("decision", "AWARDED"))
            .andExpect(status().isBadRequest());
        // Cannot reduce max_awards below awarded_count.
        putJson("admin", "/api/scholarships/" + scholarshipId, Map.of("max_awards", 0)).andExpect(status().isBadRequest());

        // Reversing Alice's award frees the slot for Bob.
        postJson("admin", "/api/scholarship-applications/" + aliceAppId + "/decision", Map.of("decision", "NOT_SELECTED"))
            .andExpect(status().isOk());
        postJson("admin", "/api/scholarship-applications/" + bobAppId + "/decision", Map.of("decision", "AWARDED"))
            .andExpect(status().isOk());
        read("alice", "/api/scholarships/" + scholarshipId)
            .andExpect(jsonPath("$.awarded_count").value(1))
            .andExpect(jsonPath("$.remaining_awards").value(0));
    }

    @Test
    void searchEngineAndAnnualManagementFilterByYearKeywordAmountStatusAndEnforceSecurity() throws Exception {
        long open2027 = createScholarship("sponsor", "Aerospace Excellence Scholarship", 2027, "4500.00");
        var closedInput = validScholarship("Closed Mechanical Award", 2027, "1500.00");
        closedInput.put("status", "CLOSED");
        closedInput.put("frequency", "ONE_TIME");
        closedInput.put("comments", "Mechanical engineering track");
        closedInput.put("max_awards", 3);
        postJson("admin", "/api/scholarships", closedInput).andExpect(status().isOk());
        var past2026 = validScholarship("2026 Computing Legacy Scholarship", 2026, "2000.00");
        past2026.put("college", "Science");
        past2026.put("comments", "Computing track");
        past2026.put("deadline", today.minusDays(5).toString());
        postJson("donor", "/api/scholarships", past2026).andExpect(status().isOk());

        // Search filters
        read("alice", "/api/scholarships?q=aerospace")
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(open2027));
        read("reviewer", "/api/scholarships?award_year=2027&status=OPEN")
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        read("support", "/api/scholarships?min_amount=2000&max_amount=4600&college=Engineering")
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        read("alice", "/api/scholarships?open_only=true")
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        read("sponsor", "/api/scholarships?mine=true")
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        read("alice", "/api/scholarships?unknown=bad").andExpect(status().isBadRequest());
        read("alice", "/api/scholarships?min_amount=5000&max_amount=1000").andExpect(status().isBadRequest());

        // Annual summary (8.1.1.1)
        read("advisor", "/api/scholarships/years")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].award_year").value(2027))
            .andExpect(jsonPath("$[0].total_scholarships").value(2))
            .andExpect(jsonPath("$[0].open_scholarships").value(1))
            .andExpect(jsonPath("$[0].closed_scholarships").value(1))
            .andExpect(jsonPath("$[0].total_award_slots").value(4))
            .andExpect(jsonPath("$[1].award_year").value(2026));
        read("alice", "/api/scholarships/years").andExpect(status().isForbidden());

        // Closed and past-deadline scholarships block new applications.
        var closedId = json.readTree(read("alice", "/api/scholarships?status=CLOSED").andReturn().getResponse().getContentAsString()).get(0).get("id").asLong();
        var pastId = json.readTree(read("alice", "/api/scholarships?award_year=2026").andReturn().getResponse().getContentAsString()).get(0).get("id").asLong();
        postJson("alice", "/api/scholarships/" + closedId + "/apply", Map.of()).andExpect(status().isBadRequest());
        postJson("alice", "/api/scholarships/" + pastId + "/apply", Map.of()).andExpect(status().isBadRequest());

        // Anonymous and missing CSRF checks
        mvc.perform(get("/api/scholarships")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/scholarships").with(user("admin")).contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void startupSeedCreatesOneVisibleExampleScholarshipIdempotently() throws Exception {
        seedData.run();
        seedData.run();
        read("alice", "/api/scholarships")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("College of Engineering Excellence Scholarship"))
            .andExpect(jsonPath("$[0].college").value("Engineering"))
            .andExpect(jsonPath("$[0].award_year").value(2027))
            .andExpect(jsonPath("$[0].status").value("OPEN"))
            .andExpect(jsonPath("$[0].question_definitions[0].id").value("goals"))
            .andExpect(jsonPath("$[0].required_documents[0]").value("ESSAY"));
    }

    @Test
    void sponsorCommunicationsCoverCycleDatesApplicantsAndAwardReportsWithPrivacyAndRollback() throws Exception {
        long sponsorScholarship = createScholarship("sponsor", "Aerospace Leadership Award", 2027, "4000.00");
        var donorInput = validScholarship("Robotics Innovation Award", 2027, "2500.00");
        donorInput.put("contact_info", "robotics-contact@example.test");
        long donorScholarship = json.readTree(postJson("donor", "/api/scholarships", donorInput)
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();

        // Prospective sponsor management (staff only, rejects duplicates and bad emails).
        postJson("alice", "/api/scholarships/prospective-sponsors", Map.of("name", "Nope", "email", "nope@example.test"))
            .andExpect(status().isForbidden());
        postJson("sponsor", "/api/scholarships/prospective-sponsors", Map.of("name", "Nope", "email", "nope@example.test"))
            .andExpect(status().isForbidden());
        postJson("advisor", "/api/scholarships/prospective-sponsors", Map.of("name", "Bad", "email", "not-an-email"))
            .andExpect(status().isBadRequest());
        String pResp = postJson("advisor", "/api/scholarships/prospective-sponsors",
            Map.of("name", "Future Engineering Partner", "email", "Partner@Example.test", "organization", "Desert Tech"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long prospectId = json.readTree(pResp).get("id").asLong();
        postJson("admin", "/api/scholarships/prospective-sponsors",
            Map.of("name", "Duplicate", "email", "partner@example.test"))
            .andExpect(status().isConflict());

        // Cycle dates validation & sending to BOTH current and prospective sponsors/donors.
        postJson("advisor", "/api/scholarships/communications/cycle-dates", Map.of(
            "award_year", "2027",
            "application_open_date", today.plusDays(10).toString(),
            "application_deadline", today.plusDays(5).toString(),
            "audience", "BOTH"
        )).andExpect(status().isBadRequest());
        postJson("advisor", "/api/scholarships/communications/cycle-dates", Map.of(
            "award_year", "2027",
            "application_open_date", today.plusDays(1).toString(),
            "application_deadline", today.plusDays(30).toString(),
            "award_notification_date", today.plusDays(45).toString(),
            "audience", "BOTH",
            "additional_recipients", "prospective2@example.test",
            "message", "New Engineering scholarship cycle is open."
        )).andExpect(status().isOk()).andExpect(jsonPath("$.queued").value(4));

        // Award report cannot be sent before an award has been granted.
        postJson("advisor", "/api/scholarships/" + sponsorScholarship + "/sponsor-communications",
            Map.of("kind", "AWARD_REPORT")).andExpect(status().isBadRequest());

        // Student submission automatically notifies the sponsoring donor/sponsor of the applicant.
        long appId = json.readTree(postJson("alice", "/api/scholarships/" + sponsorScholarship + "/apply", Map.of())
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        var sub = new LinkedHashMap<String, Object>();
        sub.put("full_name", "Alice Applicant");
        sub.put("email", "alice@example.test");
        sub.put("major", "Aerospace Engineering");
        sub.put("gpa", 3.95);
        sub.put("requires_funding", true);
        sub.put("statement", "Propulsion research");
        postJson("alice", "/api/scholarship-applications/" + appId + "/submit", sub).andExpect(status().isOk());

        read("sponsor", "/api/scholarships/communications?kind=APPLICANT_NOTIFICATION")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].status").value("PREVIEW"))
            .andExpect(jsonPath("$[0].attempts").value(1));

        // Explicit staff applicant notification + post-award report after awarding.
        postJson("advisor", "/api/scholarships/" + sponsorScholarship + "/sponsor-communications",
            Map.of("kind", "APPLICANT_NOTIFICATION", "note", "Review meeting next week."))
            .andExpect(status().isOk()).andExpect(jsonPath("$.queued").value(1));
        postJson("advisor", "/api/scholarship-applications/" + appId + "/decision", Map.of("decision", "AWARDED"))
            .andExpect(status().isOk());
        postJson("admin", "/api/scholarships/" + sponsorScholarship + "/sponsor-communications",
            Map.of("kind", "AWARD_REPORT", "note", "Funds scheduled for Fall disbursement."))
            .andExpect(status().isOk()).andExpect(jsonPath("$.queued").value(1));

        // Sponsor sees only communications addressed to them (cycle dates + 2 applicant notices + 1 award report = 4), never donor's.
        String sponsorInbox = read("sponsor", "/api/scholarships/communications")
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4))
            .andReturn().getResponse().getContentAsString();
        assertTrue(sponsorInbox.contains("Alice Applicant"));
        assertTrue(sponsorInbox.contains("Post-Award Scholarship Report"));
        assertTrue(sponsorInbox.contains("USD 4000.00"));
        assertFalse(sponsorInbox.contains("Robotics Innovation Award"));
        read("donor", "/api/scholarships/communications").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        read("alice", "/api/scholarships/communications").andExpect(status().isForbidden());

        // Retry and prospective sponsor delete work for staff, and rollback queues zero outbox rows.
        long commId = json.readTree(sponsorInbox).get(0).get("id").asLong();
        postJson("admin", "/api/scholarships/communications/" + commId + "/retry", Map.of()).andExpect(status().isOk());
        mvc.perform(delete("/api/scholarships/prospective-sponsors/" + prospectId).with(user("advisor")).with(csrf()))
            .andExpect(status().isOk());
        int countBeforeRollback = db.queryForObject("SELECT COUNT(*) FROM scholarship_sponsor_communications", Integer.class);
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(tx).execute(status -> {
            communications.sendCycleDates(accounts.active("admin"), Map.of(
                "award_year", "2028",
                "application_open_date", today.plusDays(1).toString(),
                "application_deadline", today.plusDays(10).toString(),
                "audience", "CURRENT"
            ));
            throw new IllegalStateException("rollback");
        }));
        assertEquals(countBeforeRollback, db.queryForObject("SELECT COUNT(*) FROM scholarship_sponsor_communications", Integer.class));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM scholarship_sponsor_communications WHERE award_year=2028", Integer.class));

        // Donor scholarship created with contact_info email also works when notifying.
        postJson("admin", "/api/scholarships/" + donorScholarship + "/sponsor-communications",
            Map.of("kind", "APPLICANT_NOTIFICATION")).andExpect(status().isOk()).andExpect(jsonPath("$.queued").value(2));
    }
}
