package edu.arizona.gdas;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties={"GDAS_ADMIN_PASSWORD=Test-bootstrap-password","spring.datasource.url=jdbc:h2:mem:invitations;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1","gdas.public-base-url=https://admissions.example.test"})
@AutoConfigureMockMvc
class RecommendationInvitationTests {
    @Autowired AdmissionsService accounts;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean InvitationMailer mailer;
    long aliceApplication, bobApplication;
    final String deadline = LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(4).toString();
    record Issued(long id, String login, String code, String body) {}

    @BeforeEach void setup() {
        var db = accounts.database();
        for (String table : List.of("education_transcripts","registrar_notifications","admitted_students","decision_letters","staff_messages","notification_outbox","application_payments","support_tickets","invitation_deliveries","recommendation_invitation_details","application_requests","application_reviews",
                "recommendation_letters","application_reviewers","program_advisors","invitations","messages","applications","account_reviews")) db.update("DELETE FROM "+table);
        db.update("DELETE FROM accounts WHERE username<>'admin'");
        for (String name : List.of("alice","bob","advisor")) {
            accounts.register(Map.of("username",name,"password","Test-password-403","first_name",name,"last_name","Person","email",name+"@example.test",
                "phone","555-0100","question1","First?","answer1","one","question2","Second?","answer2","two"));
            db.update("UPDATE accounts SET approved=TRUE WHERE username=?",name);
        }
        db.update("UPDATE accounts SET role='ADVISOR' WHERE username='advisor'");
        var programs = db.queryForList("SELECT id FROM programs ORDER BY id",Long.class);
        db.update("INSERT INTO applications(account_id,program_id) VALUES(?,?)",id("alice"),programs.get(0));
        aliceApplication = db.queryForObject("SELECT MAX(id) FROM applications",Long.class);
        db.update("INSERT INTO applications(account_id,program_id) VALUES(?,?)",id("bob"),programs.get(1));
        bobApplication = db.queryForObject("SELECT MAX(id) FROM applications",Long.class);
        db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)",programs.get(0),id("advisor"));
        when(mailer.send(anyString(),anyString(),anyString())).thenReturn(new InvitationMailer.Result("PREVIEW",null));
    }
    long id(String name) { return ((Number)accounts.account(name).get("id")).longValue(); }
    String path(long app) { return "/api/applications/"+app+"/invitations"; }
    Map<String,String> input(String email) { return Map.of("email",email,"deadline",deadline,"instructions","Discuss academic preparation and research potential."); }
    ResultActions postAs(String actor,String path,Map<String,String> input) throws Exception {
        return mvc.perform(post(path).with(user(actor).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(input)));
    }
    ResultActions getAs(String actor,String path) throws Exception { return mvc.perform(get(path).with(user(actor).roles("ADMIN"))); }
    String line(String body,String label) {
        var matcher=Pattern.compile("^"+Pattern.quote(label)+": (.+)$",Pattern.MULTILINE).matcher(body);
        assertTrue(matcher.find(),label);return matcher.group(1);
    }
    Issued issued(MvcResult result) throws Exception {
        var response=json.readTree(result.getResponse().getContentAsString());
        String body=response.path("email_preview").path("body").asText();
        return new Issued(response.path("invitation_id").asLong(),line(body,"Login name"),line(body,"Authorization code"),body);
    }
    Issued issue(long app,String actor,String email) throws Exception {
        return issued(postAs(actor,path(app),input(email)).andExpect(status().isOk()).andReturn());
    }
    MockHttpSession login(Issued invitation) throws Exception {
        return (MockHttpSession)mvc.perform(post("/login").with(csrf()).param("username",invitation.login()).param("password",invitation.code()))
            .andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    }

    @Test void advisorIssuesUniqueHashedExpiringCredentialsAndCompleteEmail() throws Exception {
        var first=issue(aliceApplication,"advisor"," Referee@Example.test ");
        var second=issue(bobApplication,"admin","referee@example.test");
        assertNotEquals(first.login(),second.login());assertNotEquals(first.code(),second.code());
        assertEquals(43,first.code().length());
        var row=accounts.database().queryForMap("SELECT * FROM invitations WHERE id=?",first.id());
        assertEquals(aliceApplication,row.get("application_id"));assertEquals("referee@example.test",row.get("email"));
        assertEquals(AdmissionsService.digest(first.code()),row.get("token_hash"));
        assertNotEquals(first.code(),accounts.account(first.login()).get("password_hash"));
        assertTrue(accounts.passwordEncoder().matches(first.code(),(String)accounts.account(first.login()).get("password_hash")));
        Instant expires=((java.sql.Timestamp)row.get("expires_at")).toInstant();
        assertTrue(expires.isAfter(Instant.now()));assertTrue(expires.isBefore(Instant.now().plus(Duration.ofDays(7))));
        assertEquals("https://admissions.example.test/#recommendation",line(first.body(),"Submission link"));
        assertTrue(first.body().contains("alice Person"));assertTrue(first.body().contains("application #"+aliceApplication));
        assertTrue(first.body().contains(deadline));assertTrue(first.body().contains("Discuss academic preparation"));
        String history=getAs("advisor",path(aliceApplication)).andExpect(status().isOk()).andExpect(jsonPath("$[0].deliveries[0].status").value("PREVIEW"))
            .andExpect(jsonPath("$[0].token_hash").doesNotExist()).andReturn().getResponse().getContentAsString();
        assertFalse(history.contains(first.code()));assertFalse(history.contains(AdmissionsService.digest(first.code())));
        String dashboard=getAs("alice","/api/dashboard").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(dashboard.contains(first.code()));assertFalse(dashboard.contains(first.login()));
    }

    @Test void invitationLoginCanOnlySubmitItsLetterAndCannotBeReused() throws Exception {
        var invitation=issue(aliceApplication,"advisor","ref@example.test");var session=login(invitation);
        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.invitation_account").value(true)).andExpect(jsonPath("$.invitation_version").doesNotExist());
        mvc.perform(get("/api/reference/invitation").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.first_name").value("alice")).andExpect(jsonPath("$.deadline").value(deadline));
        for(String route:List.of("/api/applications","/api/programs","/api/dashboard","/api/users","/api/support/accounts","/api/applications/"+aliceApplication))
            mvc.perform(get(route).session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/reference/letters").session(session).with(csrf()).contentType("application/json").content("{\"body\":\"Letter\",\"application_id\":\""+bobApplication+"\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/reference/letters").session(session).with(csrf()).contentType("application/json").content("{\"body\":\"My confidential recommendation.\"}")).andExpect(status().isOk());
        assertEquals(invitation.id(),accounts.database().queryForObject("SELECT invitation_id FROM recommendation_letters",Long.class));
        assertEquals(id(invitation.login()),accounts.database().queryForObject("SELECT reference_id FROM recommendation_letters",Long.class));
        mvc.perform(get("/api/reference/invitation").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/login").with(csrf()).param("username",invitation.login()).param("password",invitation.code())).andExpect(status().isUnauthorized());
        postAs("advisor",path(aliceApplication)+"/"+invitation.id()+"/resend",Map.of()).andExpect(status().isConflict());
    }

    @Test void resendRevokesOldCodesAndExistingSessionsWhilePreservingHistory() throws Exception {
        var first=issue(aliceApplication,"advisor","ref@example.test");var oldSession=login(first);
        var replacement=issued(postAs("advisor",path(aliceApplication)+"/"+first.id()+"/resend",Map.of("deadline",deadline)).andExpect(status().isOk()).andReturn());
        assertEquals(first.login(),replacement.login());assertNotEquals(first.code(),replacement.code());
        mvc.perform(post("/login").with(csrf()).param("username",first.login()).param("password",first.code())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/reference/invitation").session(oldSession)).andExpect(status().isForbidden());
        mvc.perform(post("/api/reference/letters").session(oldSession).with(csrf()).contentType("application/json").content("{\"body\":\"Old session\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/reference/invitation").session(login(replacement))).andExpect(status().isOk());
        getAs("advisor",path(aliceApplication)).andExpect(jsonPath("$[0].deliveries.length()").value(2));
        assertEquals(1,accounts.database().queryForObject("SELECT COUNT(*) FROM invitations",Integer.class));
    }

    @Test void failedDeliveryIsTrackedAfterCommitAndDoesNotRestoreOldCredentials() throws Exception {
        var first=issue(aliceApplication,"advisor","ref@example.test");var session=login(first);
        when(mailer.send(anyString(),anyString(),anyString())).thenAnswer(call->{
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            assertEquals(1,accounts.database().queryForObject("SELECT COUNT(*) FROM invitation_deliveries WHERE status='PENDING'",Integer.class));
            return new InvitationMailer.Result("FAILED","SMTP_SEND_FAILED");
        });
        postAs("advisor",path(aliceApplication)+"/"+first.id()+"/resend",Map.of()).andExpect(status().isOk())
            .andExpect(jsonPath("$.delivery_status").value("FAILED")).andExpect(jsonPath("$.email_preview").doesNotExist());
        mvc.perform(get("/api/reference/invitation").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/login").with(csrf()).param("username",first.login()).param("password",first.code())).andExpect(status().isUnauthorized());
        getAs("advisor",path(aliceApplication)).andExpect(jsonPath("$[0].deliveries[0].status").value("FAILED"))
            .andExpect(jsonPath("$[0].deliveries[1].status").value("PREVIEW"));
    }

    @Test void smtpAcceptanceIsTrackedWithoutReturningTheCode() throws Exception {
        when(mailer.send(anyString(),anyString(),anyString())).thenReturn(new InvitationMailer.Result("SMTP_ACCEPTED",null));
        postAs("advisor",path(aliceApplication),input("ref@example.test")).andExpect(status().isOk())
            .andExpect(jsonPath("$.delivery_status").value("SMTP_ACCEPTED")).andExpect(jsonPath("$.email_preview").doesNotExist());
        getAs("advisor",path(aliceApplication)).andExpect(jsonPath("$[0].deliveries[0].status").value("SMTP_ACCEPTED"));
    }

    @Test void expiryAndDisabledAccountBlockExistingSessionsAndLogin() throws Exception {
        var invitation=issue(aliceApplication,"advisor","ref@example.test");var session=login(invitation);
        accounts.database().update("UPDATE invitations SET expires_at=TIMESTAMP '2020-01-01 00:00:00' WHERE id=?",invitation.id());
        mvc.perform(get("/api/reference/invitation").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/login").with(csrf()).param("username",invitation.login()).param("password",invitation.code())).andExpect(status().isUnauthorized());
        var replacement=issued(postAs("advisor",path(aliceApplication)+"/"+invitation.id()+"/resend",Map.of()).andExpect(status().isOk()).andReturn());
        var newSession=login(replacement);
        accounts.database().update("UPDATE accounts SET approved=FALSE WHERE username=?",replacement.login());
        mvc.perform(get("/api/reference/invitation").session(newSession)).andExpect(status().isForbidden());
        postAs("advisor",path(aliceApplication)+"/"+invitation.id()+"/resend",Map.of()).andExpect(status().isConflict());
    }

    @Test void issuanceAndHistoryRequireAssignedAdvisorOrAdminAndCsrf() throws Exception {
        postAs("advisor",path(bobApplication),input("ref@example.test")).andExpect(status().isForbidden());
        for(String role:List.of("STUDENT","APPLICANT","REVIEWER","IT","REFERENCE")) {
            accounts.database().update("UPDATE accounts SET role=? WHERE username='alice'",role);
            postAs("alice",path(aliceApplication),input("ref@example.test")).andExpect(status().isForbidden());
            getAs("alice",path(aliceApplication)).andExpect(status().isForbidden());
        }
        var invitation=issue(aliceApplication,"advisor","ref@example.test");
        postAs("admin",path(bobApplication)+"/"+invitation.id()+"/resend",Map.of()).andExpect(status().isNotFound());
        getAs(invitation.login(),"/api/reference/invitation").andExpect(status().isForbidden());
        for(String route:List.of(path(aliceApplication),path(aliceApplication)+"/"+invitation.id()+"/resend")) {
            mvc.perform(post(route).with(user("advisor")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
            mvc.perform(post(route).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
        }
        accounts.database().update("DELETE FROM program_advisors WHERE account_id=?",id("advisor"));
        getAs("advisor",path(aliceApplication)).andExpect(status().isForbidden());
        postAs("advisor",path(aliceApplication)+"/"+invitation.id()+"/resend",Map.of()).andExpect(status().isForbidden());
    }

    @Test void invalidOrDuplicateRequestsDoNotCreateExtraAccountsAndFinalApplicationsRejectInvites() throws Exception {
        for(Map<String,String> request:List.of(Map.of("email","bad\r\n@example.test","deadline",deadline,"instructions","Test"),
                Map.of("email","ref@example.test","deadline","2020-01-01","instructions","Test"),
                Map.of("email","ref@example.test","deadline",deadline,"instructions","")))
            postAs("advisor",path(aliceApplication),request).andExpect(status().isBadRequest());
        assertEquals(0,accounts.database().queryForObject("SELECT COUNT(*) FROM recommendation_invitation_details",Integer.class));
        issue(aliceApplication,"advisor","ref@example.test");
        postAs("advisor",path(aliceApplication),input("REF@example.test")).andExpect(status().isConflict());
        assertEquals(1,accounts.database().queryForObject("SELECT COUNT(*) FROM recommendation_invitation_details",Integer.class));
        accounts.database().update("UPDATE applications SET decision='ADMIT' WHERE id=?",bobApplication);
        postAs("admin",path(bobApplication),input("new@example.test")).andExpect(status().isBadRequest());
    }

    @Test void newIssuanceExpiresLegacyCodesAndInvitationAccountsCannotRecoverPasswords() throws Exception {
        accounts.database().update("INSERT INTO invitations(application_id,email,token_hash,expires_at) VALUES(?,?,?,?)",aliceApplication,"ref@example.test",AdmissionsService.digest("old-token"),java.sql.Timestamp.from(Instant.now().plusSeconds(86400)));
        var invitation=issue(aliceApplication,"advisor","ref@example.test");
        assertTrue(accounts.database().queryForObject("SELECT expires_at<=CURRENT_TIMESTAMP FROM invitations WHERE token_hash=?",Boolean.class,AdmissionsService.digest("old-token")));
        mvc.perform(post("/api/recover").with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("username",invitation.login(),"password","Changed-password-403","answer1","one","answer2","two")))).andExpect(status().isBadRequest());
        login(invitation);
    }

    @Test void recommenderIdentityIsPersistedAndConfidentialLetterMetadataIsStaffOnly() throws Exception {
        Map<String,String> request=new HashMap<>(input("ref@example.test"));
        request.put("recommender_name","Dr. Ada Lovelace");
        var invitation=issued(postAs("advisor",path(aliceApplication),request).andExpect(status().isOk()).andReturn());
        getAs("advisor",path(aliceApplication)).andExpect(jsonPath("$[0].recommender_name").value("Dr. Ada Lovelace"));
        var session=login(invitation);
        mvc.perform(post("/api/reference/letters").session(session).with(csrf()).contentType("application/json")
                .content("{\"body\":\"<script>confidential()</script>\"}"))
            .andExpect(status().isOk());
        getAs("admin","/api/applications/"+aliceApplication+"/letters")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].recommender_name").value("Dr. Ada Lovelace"))
            .andExpect(jsonPath("$[0].recommender_email").value("ref@example.test"))
            .andExpect(jsonPath("$[0].applicant_first_name").value("alice"))
            .andExpect(jsonPath("$[0].program_name").isNotEmpty())
            .andExpect(jsonPath("$[0].body").value("<script>confidential()</script>"));
        mvc.perform(get("/api/applications/"+aliceApplication+"/letters").with(user("alice")))
            .andExpect(status().isForbidden());
    }
}

