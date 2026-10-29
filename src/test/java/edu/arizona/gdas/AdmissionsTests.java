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
@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:tests;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class AdmissionsTests {
 @Autowired AdmissionsService s; @Autowired MockMvc mvc;
 Map<String,String> registration(String name){return Map.of("username",name,"password","Test-password-403","first_name","Test","last_name","Applicant","email","test@example.test","phone","555-0100","question1","First question?","answer1","answerone","question2","Second question?","answer2","answertwo");}
 void create(String name){s.register(registration(name));}
 void enable(String name){s.database().update("UPDATE accounts SET approved=TRUE WHERE username=?",name);}
 @BeforeEach void clean(){s.database().update("DELETE FROM application_requests");s.database().update("DELETE FROM application_reviews");s.database().update("DELETE FROM recommendation_letters");s.database().update("DELETE FROM application_reviewers");s.database().update("DELETE FROM program_advisors");s.database().update("DELETE FROM invitations");s.database().update("DELETE FROM messages");s.database().update("DELETE FROM applications");s.database().update("DELETE FROM account_reviews");s.database().update("DELETE FROM accounts WHERE username<>'admin'");}
 @Test void registrationIsPendingAndHashesSecrets(){create("alice");var u=s.account("alice");assertEquals("STUDENT",u.get("role"));assertEquals(false,u.get("approved"));assertNotEquals("Test-password-403",u.get("password_hash"));assertTrue(s.passwordEncoder().matches("answerone",(String)u.get("answer1")));assertThrows(BadCredentialsException.class,()->s.authenticate("alice","Test-password-403"));}
 @Test void fifthFailureLocksEvenCorrectPassword(){create("alice");enable("alice");for(int i=0;i<5;i++)assertThrows(BadCredentialsException.class,()->s.authenticate("alice","wrong"));assertEquals(5,s.account("alice").get("failures"));assertThrows(BadCredentialsException.class,()->s.authenticate("alice","Test-password-403"));}
 @Test void successfulLoginClearsFailures(){create("alice");enable("alice");assertThrows(BadCredentialsException.class,()->s.authenticate("alice","wrong"));s.authenticate("alice","Test-password-403");assertEquals(0,s.account("alice").get("failures"));}
 @Test void recoveryNeedsBothAnswers(){create("alice");assertThrows(Exception.class,()->s.recover(Map.of("username","alice","answer1","answerone","answer2","wrong","password","Changed-password-403")));s.recover(Map.of("username","alice","answer1","answerone","answer2","answertwo","password","Changed-password-403"));assertTrue(s.passwordEncoder().matches("Changed-password-403",(String)s.account("alice").get("password_hash")));}
 @Test void anonymousAndCsrfRequestsDenied() throws Exception {mvc.perform(get("/api/programs")).andExpect(status().isUnauthorized());mvc.perform(post("/api/register").contentType("application/json").content("{}")).andExpect(status().isForbidden());}
 @Test void applicantCannotManageUsersOrPrograms() throws Exception {create("alice");enable("alice");mvc.perform(get("/api/users").with(user("alice"))).andExpect(status().isForbidden());mvc.perform(post("/api/programs").with(user("alice")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());}
 @Test void ownerIsolationAndDraftPersistence() throws Exception {
  create("alice");enable("alice");create("bob");enable("bob");long program=s.database().queryForObject("SELECT MIN(id) FROM programs",Long.class);
  mvc.perform(post("/api/applications").with(user("alice")).with(csrf()).contentType("application/json").content("{\"program_id\":\""+program+"\"}")).andExpect(status().isOk());
  long id=s.database().queryForObject("SELECT MIN(id) FROM applications",Long.class);
  mvc.perform(post("/api/applications/"+id).with(user("bob")).with(csrf()).contentType("application/json").content("{\"full_name\":\"Intruder\"}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/applications/"+id).with(user("alice")).with(csrf()).contentType("application/json").content("{\"full_name\":\"Alice\"}")).andExpect(status().isOk());
  assertTrue(s.database().queryForObject("SELECT details FROM applications WHERE id=?",String.class,id).contains("Alice"));
  String token=s.invite(id,s.account("alice"),"ref@example.test");var invitation=s.database().queryForMap("SELECT * FROM invitations");assertNotEquals(token,invitation.get("token_hash"));assertEquals(AdmissionsService.digest(token),invitation.get("token_hash"));assertTrue(((java.sql.Timestamp)invitation.get("expires_at")).toInstant().isAfter(java.time.Instant.now()));
 }
 @Test void disabledSessionCannotReadRecords() throws Exception {create("alice");mvc.perform(get("/api/applications").with(user("alice"))).andExpect(status().isForbidden());}
 @Test void realLoginAndApprovalWorkflow() throws Exception {
  create("alice");
  mvc.perform(post("/login").with(csrf()).param("username","alice").param("password","Test-password-403")).andExpect(status().isUnauthorized());
  long id=((Number)s.account("alice").get("id")).longValue();
  mvc.perform(post("/api/users/"+id+"/review").with(user("admin")).with(csrf()).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isOk());
  var audit=s.database().queryForMap("SELECT * FROM account_reviews WHERE account_id=?",id);
  assertEquals("APPROVE",audit.get("decision"));assertEquals(s.account("admin").get("id"),audit.get("administrator_id"));assertNotNull(audit.get("created_at"));
  var result=mvc.perform(post("/login").with(csrf()).param("username","alice").param("password","Test-password-403")).andExpect(status().isNoContent()).andReturn();
  mvc.perform(get("/api/me").session((MockHttpSession)result.getRequest().getSession(false))).andExpect(status().isOk()).andExpect(jsonPath("$.username").value("alice")).andExpect(jsonPath("$.password_hash").doesNotExist());
  mvc.perform(get("/api/programs").session((MockHttpSession)result.getRequest().getSession(false))).andExpect(status().isOk());
 }
 long accountId(String username){return ((Number)s.account(username).get("id")).longValue();}
 int reviewCount(){return s.database().queryForObject("SELECT COUNT(*) FROM account_reviews",Integer.class);}
 @Test void rejectionIsRecordedAndRecoveryCannotEnableAccount() throws Exception {
  create("alice");long id=accountId("alice");
  mvc.perform(post("/api/users/"+id+"/review").with(user("admin")).with(csrf()).contentType("application/json").content("{\"decision\":\"REJECT\"}")).andExpect(status().isOk());
  assertEquals(false,s.account("alice").get("approved"));assertEquals("REJECTED",s.publicUser(s.account("alice")).get("approval_status"));
  mvc.perform(get("/api/users/"+id+"/reviews").with(user("admin"))).andExpect(status().isOk()).andExpect(jsonPath("$[0].decision").value("REJECT")).andExpect(jsonPath("$[0].administrator").value("admin")).andExpect(jsonPath("$[0].created_at").isNotEmpty());
  s.recover(Map.of("username","alice","answer1","answerone","answer2","answertwo","password","Changed-password-403"));
  mvc.perform(post("/login").with(csrf()).param("username","alice").param("password","Changed-password-403")).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/programs").with(user("alice"))).andExpect(status().isForbidden());
 }
 @Test void pendingAccountsCannotUseProtectedFeatures() throws Exception {
  create("alice");assertEquals("PENDING",s.publicUser(s.account("alice")).get("approval_status"));
  for(String path:List.of("/api/me","/api/programs","/api/applications","/api/users"))mvc.perform(get(path).with(user("alice"))).andExpect(status().isForbidden());
  mvc.perform(post("/api/applications").with(user("alice")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
 }
 @Test void reviewAndHistoryRequireAnActiveAdministrator() throws Exception {
  create("alice");create("actor");enable("actor");long id=accountId("alice");String path="/api/users/"+id;
  mvc.perform(post(path+"/review").with(csrf()).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isUnauthorized());
  mvc.perform(get(path+"/reviews")).andExpect(status().isUnauthorized());
  mvc.perform(post(path+"/review").with(user("admin")).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isForbidden());
  for(String role:List.of("APPLICANT","ADVISOR","REVIEWER","IT","REFERENCE")){
   s.database().update("UPDATE accounts SET role=? WHERE username='actor'",role);
   for(String decision:List.of("APPROVE","REJECT"))mvc.perform(post(path+"/review").with(user("actor").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"decision\":\""+decision+"\"}")).andExpect(status().isForbidden());
   mvc.perform(get(path+"/reviews").with(user("actor"))).andExpect(status().isForbidden());
   mvc.perform(post(path).with(user("actor")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  }
  s.database().update("UPDATE accounts SET role='ADMIN',approved=FALSE WHERE username='actor'");
  mvc.perform(post(path+"/review").with(user("actor")).with(csrf()).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isForbidden());
  mvc.perform(get(path+"/reviews").with(user("actor"))).andExpect(status().isForbidden());
  assertEquals(0,reviewCount());assertEquals(false,s.account("alice").get("approved"));
 }
 @Test void invalidReviewsAndSelfRejectionDoNotChangeAccounts() throws Exception {
  create("alice");long id=accountId("alice");
  for(String body:List.of("{}","{\"decision\":null}","{\"decision\":\"INVALID\"}"))mvc.perform(post("/api/users/"+id+"/review").with(user("admin")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
  mvc.perform(post("/api/users/-1/review").with(user("admin")).with(csrf()).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isNotFound());
  mvc.perform(get("/api/users/-1/reviews").with(user("admin"))).andExpect(status().isNotFound());
  mvc.perform(post("/api/users/"+accountId("admin")+"/review").with(user("admin")).with(csrf()).contentType("application/json").content("{\"decision\":\"REJECT\"}")).andExpect(status().isBadRequest());
  assertEquals(0,reviewCount());assertEquals(true,s.account("admin").get("approved"));assertEquals(false,s.account("alice").get("approved"));
 }
 @Test void repeatedDecisionsAreIdempotentAndHistoryIsPreserved(){
  create("alice");long id=accountId("alice");
  for(String decision:List.of("REJECT","REJECT","APPROVE","APPROVE","REJECT","REJECT"))s.reviewAccount("admin",id,decision);
  assertEquals(List.of("REJECT","APPROVE","REJECT"),s.accountReviews("admin",id).stream().map(r->r.get("decision")).toList());
  assertEquals(false,s.account("alice").get("approved"));
 }
 @Test void rejectionRevokesAnExistingSession() throws Exception {
  create("alice");long id=accountId("alice");s.reviewAccount("admin",id,"APPROVE");
  var result=mvc.perform(post("/login").with(csrf()).param("username","alice").param("password","Test-password-403")).andExpect(status().isNoContent()).andReturn();
  var session=(MockHttpSession)result.getRequest().getSession(false);
  mvc.perform(get("/api/programs").session(session)).andExpect(status().isOk());s.reviewAccount("admin",id,"REJECT");
  mvc.perform(get("/api/programs").session(session)).andExpect(status().isForbidden());
  mvc.perform(post("/login").with(csrf()).param("username","alice").param("password","Test-password-403")).andExpect(status().isUnauthorized());
 }
 @Test void profileApprovalChangesAreAuditedAndFailedEditsRollBack() throws Exception {
  create("alice");long id=accountId("alice");String path="/api/users/"+id;
  String profile="{\"role\":\"APPLICANT\",\"approved\":\"true\",\"first_name\":\"Test\",\"last_name\":\"Applicant\",\"email\":\"test@example.test\",\"phone\":\"555-0100\"}";
  mvc.perform(post(path).with(user("admin")).with(csrf()).contentType("application/json").content(profile.replace("\"true\"","null"))).andExpect(status().isBadRequest());
  mvc.perform(post(path).with(user("admin")).with(csrf()).contentType("application/json").content(profile.replace("true","false"))).andExpect(status().isOk());
  assertEquals(0,reviewCount());assertEquals("PENDING",s.publicUser(s.account("alice")).get("approval_status"));
  mvc.perform(post(path).with(user("admin")).with(csrf()).contentType("application/json").content(profile.replace("555-0100",""))).andExpect(status().isBadRequest());
  assertEquals(0,reviewCount());assertEquals(false,s.account("alice").get("approved"));
  for(int i=0;i<2;i++)mvc.perform(post(path).with(user("admin")).with(csrf()).contentType("application/json").content(profile)).andExpect(status().isOk());
  assertEquals(1,reviewCount());assertEquals(true,s.account("alice").get("approved"));
  mvc.perform(post(path).with(user("admin")).with(csrf()).contentType("application/json").content(profile.replace("true","false"))).andExpect(status().isOk());
  assertEquals(2,reviewCount());assertEquals("REJECTED",s.publicUser(s.account("alice")).get("approval_status"));
 }
}
