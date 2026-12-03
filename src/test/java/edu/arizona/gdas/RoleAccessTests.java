package edu.arizona.gdas;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties={"GDAS_ADMIN_PASSWORD=Test-bootstrap-password","spring.datasource.url=jdbc:h2:mem:roles;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class RoleAccessTests {
 @Autowired AdmissionsService service;
 @Autowired MockMvc mvc;
 @Autowired ObjectMapper json;
 long program1,program2,application1,application2,application3;

 @BeforeEach void setup(){
  var db=service.database();
  for(String table:List.of("education_transcripts","registrar_notifications","admitted_students","decision_letters","staff_messages","notification_outbox","application_payments","support_tickets","application_documents","invitation_deliveries", "recommendation_invitation_details", "application_requests","application_reviews","recommendation_letters","application_reviewers","program_advisors","invitations","messages","applications","account_reviews"))db.update("DELETE FROM "+table);
  db.update("DELETE FROM accounts WHERE username<>'admin'");
  for(String[] entry:new String[][]{{"alice","STUDENT"},{"bob","APPLICANT"},{"advisor","ADVISOR"},{"reviewer","REVIEWER"},{"support","IT"},{"referee","REFERENCE"},{"otherref","REFERENCE"}}){
   service.register(Map.of("username",entry[0],"password","Test-password-403","first_name","Test","last_name","Person","email",entry[0]+"@example.test","phone","555-0100","question1","First question?","answer1","first","question2","Second question?","answer2","second"));
   db.update("UPDATE accounts SET approved=TRUE,role=? WHERE username=?",entry[1],entry[0]);
  }
  var programs=db.queryForList("SELECT id FROM programs ORDER BY id",Long.class);program1=programs.get(0);program2=programs.get(1);
  application1=createApplication("alice",program1);application2=createApplication("bob",program2);application3=createApplication("bob",program1);
 }
 long id(String name){return ((Number)service.account(name).get("id")).longValue();}
 long createApplication(String name,long program){
  service.database().update("INSERT INTO applications(account_id,program_id,details) VALUES(?,?,?)",id(name),program,"{\"full_name\":\""+name+"\"}");
  return service.database().queryForObject("SELECT MAX(id) FROM applications",Long.class);
 }
 ResultActions read(String name,String path) throws Exception{return mvc.perform(get(path).with(user(name).roles("ADMIN")));}
 ResultActions write(String name,String path,Object body) throws Exception{return mvc.perform(post(path).with(user(name).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(body)));}
 void assign(String type,String name,long resource,boolean assigned) throws Exception{
  write("admin","/api/assignments",Map.of("type",type,"account_id",String.valueOf(id(name)),"resource_id",String.valueOf(resource),"assigned",String.valueOf(assigned))).andExpect(status().isOk());
 }
 Map<String,String> program(long id){
  var result=new HashMap<String,String>();service.database().queryForMap("SELECT * FROM programs WHERE id=?",id).forEach((k,v)->result.put(k,String.valueOf(v)));return result;
 }
 Map<String,String> review(){return Map.of("comments","Strong academic preparation","recommendation","RECOMMEND","review_status","COMPLETED");}
 Map<String,String> profile(String name){var u=service.account(name);return Map.of("first_name","Updated","last_name","Person","email",u.get("email").toString(),"phone","555-0100");}
 String invite(long application,String email){String token=UUID.randomUUID().toString();service.database().update("INSERT INTO invitations(application_id,email,token_hash,expires_at) VALUES(?,?,?,?)",application,email,AdmissionsService.digest(token),java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(86400)));return token;}

 @Test void studentsOnlyAccessTheirOwnRecordsAndCannotEscalateTheirProfile() throws Exception{
  read("alice","/api/applications").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(application1));
  read("bob","/api/applications").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
  for(String suffix:List.of("","/messages")){
   read("alice","/api/applications/"+application1+suffix).andExpect(status().isOk());
   read("alice","/api/applications/"+application2+suffix).andExpect(status().isForbidden());
  }
  write("alice","/api/applications/"+application1,Map.of("full_name","Alice Updated")).andExpect(status().isOk());
  write("alice","/api/applications/"+application2,Map.of("full_name","Intruder")).andExpect(status().isForbidden());
  write("alice","/api/applications/"+application2+"/invitations",Map.of("email","referee@example.test")).andExpect(status().isForbidden());
  write("alice","/api/applications",Map.of("program_id",String.valueOf(program2))).andExpect(status().isOk());
  write("alice","/api/me",profile("alice")).andExpect(status().isOk());assertEquals("Updated",service.account("alice").get("first_name"));assertEquals("Test",service.account("bob").get("first_name"));
  var escalation=new HashMap<>(profile("alice"));escalation.put("role","ADMIN");escalation.put("approved","true");escalation.put("id",String.valueOf(id("bob")));
  write("alice","/api/me",escalation).andExpect(status().isBadRequest());assertEquals("STUDENT",service.account("alice").get("role"));
  read("alice","/api/applications/"+application1+"/letters").andExpect(status().isForbidden());
  read("alice","/api/applications/"+application1+"/reviews").andExpect(status().isForbidden());
 }
 @Test void advisorCanCreateProgramsAndEditAssignedApplicationsWithoutFinalDecisions() throws Exception{
  read("advisor","/api/programs").andExpect(jsonPath("$.length()").value(3));assign("ADVISOR","advisor",program1,true);
  read("advisor","/api/programs").andExpect(jsonPath("$.length()").value(3));
  read("advisor","/api/applications").andExpect(jsonPath("$.length()").value(2));
  write("advisor","/api/programs",program(program1)).andExpect(status().isOk());
  write("advisor","/api/programs",program(program2)).andExpect(status().isForbidden());
  var newProgram=program(program1);newProgram.remove("id");write("advisor","/api/programs",newProgram).andExpect(status().isOk());
  for(String suffix:List.of("","/messages","/reviews","/letters")){
   read("advisor","/api/applications/"+application1+suffix).andExpect(status().isOk());
   read("advisor","/api/applications/"+application2+suffix).andExpect(status().isForbidden());
  }
  write("advisor","/api/applications/"+application1+"/messages",Map.of("body","Your application is awaiting review.")).andExpect(status().isOk());
  read("alice","/api/applications/"+application1+"/messages").andExpect(jsonPath("$[0].body").value("Your application is awaiting review."));
  write("advisor","/api/applications/"+application2+"/messages",Map.of("body","Unauthorized")).andExpect(status().isForbidden());
  write("advisor","/api/applications/"+application1,Map.of("full_name","Changed")).andExpect(status().isOk());
  write("advisor","/api/applications/"+application2+"/invitations",Map.of("email","referee@example.test")).andExpect(status().isForbidden());
  write("advisor","/api/applications/"+application1+"/reviews",review()).andExpect(status().isOk());
 }
 @Test void reviewerCanSubmitOnlyTheirAssignedReviewWithoutChangingAdmissionData() throws Exception{
  assign("REVIEWER","reviewer",application1,true);assign("ADVISOR","advisor",program1,true);
  read("reviewer","/api/applications").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(application1));
  read("reviewer","/api/programs").andExpect(jsonPath("$.length()").value(3));
  for(long unauthorized:List.of(application2,application3)){
   for(String suffix:List.of("","/messages","/reviews","/letters"))read("reviewer","/api/applications/"+unauthorized+suffix).andExpect(status().isForbidden());
   write("reviewer","/api/applications/"+unauthorized+"/reviews",review()).andExpect(status().isForbidden());
  }
  read("advisor","/api/applications/"+application1+"/reviews").andExpect(jsonPath("$[0].review_status").value("NOT_STARTED"));
  write("reviewer","/api/applications/"+application1+"/reviews",review()).andExpect(status().isOk());
  read("advisor","/api/applications/"+application1+"/reviews").andExpect(jsonPath("$[0].review_status").value("COMPLETED"));
  var injected=new HashMap<>(review());injected.put("decision","ADMIT");write("reviewer","/api/applications/"+application1+"/reviews",injected).andExpect(status().isBadRequest());
  read("alice","/api/applications/"+application1).andExpect(jsonPath("$.decision").value("UNDECIDED")).andExpect(jsonPath("$.status").value("IN_PROCESS"));
  write("reviewer","/api/applications/"+application1,Map.of("full_name","Changed")).andExpect(status().isForbidden());
  write("reviewer","/api/applications/"+application1+"/messages",Map.of("body","Changed")).andExpect(status().isForbidden());
  write("reviewer","/api/programs",program(program1)).andExpect(status().isForbidden());
 }
 @Test void onlyCollegeAdminMakesFinalDecisionsWhileAdvisorsHaveScopedReports() throws Exception{
  assign("ADVISOR","advisor",program1,true);assign("REVIEWER","reviewer",application1,true);
  for(String name:List.of("alice","bob","reviewer","support","referee")){
   write(name,"/api/applications/"+application1+"/status",Map.of("status","IN_REVIEW")).andExpect(status().isForbidden());
   write(name,"/api/applications/"+application1+"/decision",Map.of("decision","ADMIT")).andExpect(status().isForbidden());
   read(name,"/api/reports").andExpect(status().isForbidden());
  }
  read("advisor","/api/reports").andExpect(status().isOk());
  write("advisor","/api/applications/"+application1+"/decision",Map.of("decision","ADMIT")).andExpect(status().isForbidden());
  read("admin","/api/applications").andExpect(jsonPath("$.length()").value(3));
  write("admin","/api/applications/"+application2,Map.of("full_name","Admin correction")).andExpect(status().isOk());
  write("admin","/api/applications/"+application1+"/status",Map.of("status","IN_REVIEW")).andExpect(status().isBadRequest());
  write("alice","/api/applications/"+application1,BackendFixtures.completeApplication()).andExpect(status().isOk());
  BackendFixtures.supportingDocuments(mvc,"alice",application1);
  write("alice","/api/applications/"+application1+"/submit",Map.of()).andExpect(status().isOk());
  write("admin","/api/applications/"+application1+"/review-ready",Map.of("due_date",java.time.LocalDate.now(java.time.ZoneId.of("America/Phoenix")).plusDays(7).toString())).andExpect(status().isOk());
  write("advisor","/api/applications/"+application1+"/department-decision",Map.of("decision","RECOMMEND")).andExpect(status().isOk());
  write("admin","/api/applications/"+application1+"/decision",Map.of("decision","ADMIT")).andExpect(status().isOk());
  read("alice","/api/applications/"+application1).andExpect(jsonPath("$.decision").value("ADMIT"));
  read("admin","/api/reports").andExpect(status().isOk());
  for(String name:List.of("alice","admin"))write(name,"/api/applications/"+application1,Map.of("full_name","Too late")).andExpect(status().isBadRequest());
  write("reviewer","/api/applications/"+application1+"/reviews",review()).andExpect(status().isBadRequest());
  write("admin","/api/applications/"+application1+"/decision",Map.of("decision","DENY")).andExpect(status().isBadRequest());
 }
 @Test void itCanManageNonprivilegedAccountsButCannotReadAcademicDataOrChangeRoles() throws Exception{
  service.database().update("UPDATE accounts SET failures=5,recovery_failures=5,approved=FALSE WHERE username='alice'");
  var before=service.account("alice");
  read("support","/api/support/accounts").andExpect(status().isOk()).andExpect(jsonPath("$[0].password_hash").doesNotExist()).andExpect(jsonPath("$[0].email").doesNotExist()).andExpect(jsonPath("$[0].question1").doesNotExist()).andExpect(jsonPath("$[0].role").doesNotExist());
  write("support","/api/support/accounts/"+id("alice")+"/unlock",Map.of("role","ADMIN","approved","true","password","Changed-password-403")).andExpect(status().isOk());
  var after=service.account("alice");assertEquals(0,after.get("failures"));assertEquals(0,after.get("recovery_failures"));assertEquals(before.get("approved"),after.get("approved"));assertEquals(before.get("role"),after.get("role"));assertEquals(before.get("password_hash"),after.get("password_hash"));
  for(String path:List.of("/api/applications","/api/assignments","/api/applications/"+application1,"/api/applications/"+application1+"/letters","/api/applications/"+application1+"/reviews"))read("support",path).andExpect(status().isForbidden());
  var contact=new HashMap<>(profile("bob"));contact.put("role","APPLICANT");contact.put("approved","true");write("support","/api/users/"+id("bob"),contact).andExpect(status().isOk());
  write("support","/api/users/"+id("bob")+"/review",Map.of("decision","APPROVE")).andExpect(status().isOk());
  write("support","/api/support/accounts/-1/unlock",Map.of()).andExpect(status().isNotFound());
 }
 @Test void referenceCanSubmitOnlyAnInvitedLetterOnceAndCannotReadApplications() throws Exception{
  String token=invite(application1,"referee@example.test");
  write("otherref","/api/reference/letters",Map.of("token",token,"body","Wrong author")).andExpect(status().isForbidden());
  write("alice","/api/reference/letters",Map.of("token",token,"body","Wrong role")).andExpect(status().isForbidden());
  write("referee","/api/reference/letters",Map.of("token",token,"body","A strong recommendation.")).andExpect(status().isOk());
  write("referee","/api/reference/letters",Map.of("token",token,"body","Replacement")).andExpect(status().isForbidden());
  assertEquals(1,service.database().queryForObject("SELECT COUNT(*) FROM recommendation_letters",Integer.class));
  assertEquals(id("referee"),service.database().queryForObject("SELECT reference_id FROM recommendation_letters",Long.class));
  read("admin","/api/applications/"+application1+"/letters").andExpect(jsonPath("$[0].body").value("A strong recommendation."));
  for(String path:List.of("/api/applications","/api/users","/api/applications/"+application1,"/api/applications/"+application1+"/messages","/api/applications/"+application1+"/letters","/api/support/accounts"))read("referee",path).andExpect(status().isForbidden());
 }
 @Test void expiredInvalidAndMalformedLetterSubmissionsDoNotConsumeAnInvitation() throws Exception{
  String token=invite(application1,"referee@example.test");
  write("referee","/api/reference/letters",Map.of("token",token,"body","")).andExpect(status().isBadRequest());
  write("referee","/api/reference/letters",Map.of("token","not-a-token","body","Letter")).andExpect(status().isForbidden());
  assertEquals(false,service.database().queryForObject("SELECT used FROM invitations",Boolean.class));
  service.database().update("UPDATE invitations SET expires_at=TIMESTAMP '2020-01-01 00:00:00'");
  write("referee","/api/reference/letters",Map.of("token",token,"body","Letter")).andExpect(status().isForbidden());
  assertEquals(0,service.database().queryForObject("SELECT COUNT(*) FROM recommendation_letters",Integer.class));
  assertEquals(false,service.database().queryForObject("SELECT used FROM invitations",Boolean.class));
 }
 @Test void roleChangesCannotRetainFormerStudentOwnershipPrivileges() throws Exception{
  for(String role:List.of("ADVISOR","REVIEWER","REFERENCE","IT","UNKNOWN")){
   service.database().update("UPDATE accounts SET role=? WHERE username='alice'",role);
   read("alice","/api/applications/"+application1).andExpect(status().isForbidden());
   write("alice","/api/applications/"+application1,Map.of("full_name","Changed")).andExpect(status().isForbidden());
   write("alice","/api/applications/"+application1+"/invitations",Map.of("email","referee@example.test")).andExpect(status().isForbidden());
  }
 }
 @Test void removingAssignmentsAndChangingRolesTakesEffectInExistingSessions() throws Exception{
  assign("REVIEWER","reviewer",application1,true);
  var login=mvc.perform(post("/login").with(csrf()).param("username","reviewer").param("password","Test-password-403")).andExpect(status().isNoContent()).andReturn();
  var session=(MockHttpSession)login.getRequest().getSession(false);
  mvc.perform(get("/api/applications/"+application1).session(session)).andExpect(status().isOk());
  assign("REVIEWER","reviewer",application1,false);
  mvc.perform(get("/api/applications/"+application1).session(session)).andExpect(status().isForbidden());
  assign("REVIEWER","reviewer",application1,true);
  var profile=new HashMap<>(profile("reviewer"));profile.put("role","IT");profile.put("approved","true");
  write("admin","/api/users/"+id("reviewer"),profile).andExpect(status().isOk());
  mvc.perform(get("/api/applications/"+application1).session(session)).andExpect(status().isForbidden());
  assertEquals(0,service.database().queryForObject("SELECT COUNT(*) FROM application_reviewers WHERE account_id=?",Integer.class,id("reviewer")));
 }
 @Test void assignmentsAndSupportAreDeniedToOtherRolesAndInvalidTargetsRejected() throws Exception{
  var assignment=Map.of("type","ADVISOR","account_id",String.valueOf(id("advisor")),"resource_id",String.valueOf(program1),"assigned","true");
  for(String name:List.of("alice","bob","advisor","reviewer","support","referee")){
   read(name,"/api/assignments").andExpect(status().isForbidden());write(name,"/api/assignments",assignment).andExpect(status().isForbidden());
   if(!name.equals("support")){
    read(name,"/api/support/accounts").andExpect(status().isForbidden());write(name,"/api/support/accounts/"+id("bob")+"/unlock",Map.of()).andExpect(status().isForbidden());
   }
  }
  var invalid=new HashMap<>(assignment);invalid.put("account_id",String.valueOf(id("alice")));write("admin","/api/assignments",invalid).andExpect(status().isBadRequest());
  invalid=new HashMap<>(assignment);invalid.put("resource_id","-1");write("admin","/api/assignments",invalid).andExpect(status().isNotFound());
  service.database().update("UPDATE accounts SET approved=FALSE WHERE username='advisor'");write("admin","/api/assignments",assignment).andExpect(status().isBadRequest());
 }
 @Test void pendingActorsAnonymousRequestsAndMissingCsrfCannotUseNewFunctions() throws Exception{
  for(String path:List.of("/api/assignments","/api/support/accounts","/api/reports","/api/applications/"+application1+"/reviews"))mvc.perform(get(path)).andExpect(status().isUnauthorized());
  for(String path:List.of("/api/assignments","/api/support/accounts/"+id("alice")+"/unlock","/api/reference/letters","/api/applications/"+application1+"/decision","/api/me")){
   mvc.perform(post(path).with(user("admin")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
   mvc.perform(post(path).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
  }
  for(String name:List.of("advisor","reviewer","support","referee"))service.database().update("UPDATE accounts SET approved=FALSE WHERE username=?",name);
  read("advisor","/api/programs").andExpect(status().isForbidden());
  write("reviewer","/api/applications/"+application1+"/reviews",review()).andExpect(status().isForbidden());
  write("support","/api/support/accounts/"+id("alice")+"/unlock",Map.of()).andExpect(status().isForbidden());
  write("referee","/api/reference/letters",Map.of("token","test","body","Letter")).andExpect(status().isForbidden());
 }
}

