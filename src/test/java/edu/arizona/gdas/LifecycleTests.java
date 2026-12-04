package edu.arizona.gdas;

import java.util.*;
import java.time.*;
import java.util.concurrent.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties={"GDAS_ADMIN_PASSWORD=Test-bootstrap-password","gdas.mail.mode=preview","spring.datasource.url=jdbc:h2:mem:lifecycle;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class LifecycleTests {
 @Autowired AdmissionsService accounts;@Autowired LifecycleService lifecycle;@Autowired ApplicationSearchService search;
 @Autowired NotificationService notifications;@Autowired JdbcTemplate db;@Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired PlatformTransactionManager tx;
 long application,otherApplication,program;
 @BeforeEach void setup() throws Exception {
  for(String table:List.of("education_transcripts","registrar_notifications","admitted_students","decision_letters","staff_messages","notification_outbox","application_payments","support_tickets","application_documents","recommendation_letter_attachments","invitation_deliveries","recommendation_invitation_details","application_requests","application_reviews","recommendation_letters","application_reviewers","program_advisors","invitations","messages","applications","account_reviews"))db.update("DELETE FROM "+table);
  db.update("DELETE FROM accounts WHERE username<>'admin'");
  for(var entry:Map.of("alice","STUDENT","bob","STUDENT","advisor","ADVISOR","reviewer","REVIEWER","otherreviewer","REVIEWER","support","IT").entrySet()){
   accounts.register(Map.of("username",entry.getKey(),"password","Lifecycle-test-password","first_name",entry.getKey(),"last_name","Test","email",entry.getKey()+"@example.test","phone","555-0101","question1","One?","answer1","One","question2","Two?","answer2","Two"));
   db.update("UPDATE accounts SET role=?,approved=TRUE WHERE username=?",entry.getValue(),entry.getKey());
  }
  program=db.queryForObject("SELECT MIN(id) FROM programs",Long.class);
  db.update("UPDATE programs SET deadline=?,tuition_resident=500,tuition_nonresident=1200 WHERE id=?",LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(60),program);
  application=create("alice",program);otherApplication=create("bob",program);
  db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)",program,id("advisor"));
  db.update("INSERT INTO application_reviewers(application_id,account_id) VALUES(?,?)",application,id("reviewer"));
  write("alice",path()+"",BackendFixtures.completeApplication()).andExpect(status().isOk());
  BackendFixtures.supportingDocuments(mvc,"alice",application);
 }
 long id(String name){return ((Number)accounts.account(name).get("id")).longValue();}
 long create(String name,long program) throws Exception {return json.readTree(write(name,"/api/applications",Map.of("program_id",String.valueOf(program))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();}
 String path(){return "/api/applications/"+application;}
 ResultActions write(String name,String path,Object input) throws Exception{return mvc.perform(post(path).with(user(name)).with(csrf()).contentType("application/json").content(json.writeValueAsString(input)));}
 ResultActions read(String name,String path) throws Exception{return mvc.perform(get(path).with(user(name)));}
 void submitted() throws Exception{write("alice",path()+"/submit",Map.of()).andExpect(status().isOk());}
 void admitted() throws Exception{submitted();write("advisor",path()+"/department-decision",Map.of("decision","RECOMMEND")).andExpect(status().isOk());write("admin",path()+"/decision",Map.of("decision","ADMIT")).andExpect(status().isOk());}
 @Test void acceptanceCreatesExactlyOneStudentAndRegistrarEventWithSnapshot() throws Exception {
  admitted();write("alice",path()+"/acceptance",Map.of("agreement","false")).andExpect(status().isBadRequest());
  write("bob",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isForbidden());
  write("reviewer",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isForbidden());
  write("alice",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isOk()).andExpect(jsonPath("$.existing").value(false));
  write("alice",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isOk()).andExpect(jsonPath("$.existing").value(true));
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM admitted_students",Integer.class));assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM registrar_notifications",Integer.class));
  var record=db.queryForMap("SELECT * FROM admitted_students");assertEquals(500,((java.math.BigDecimal)record.get("tuition_per_unit")).intValue());
  var snapshot=json.readTree(record.get("details").toString());assertEquals("Alice Applicant",snapshot.get("full_name").asText());assertEquals(1,snapshot.get("education").size());assertEquals(1,snapshot.get("transcripts").size());
  read("alice",path()+"/lifecycle").andExpect(jsonPath("$.intent").value(true)).andExpect(jsonPath("$.registrar").doesNotExist());
  read("advisor",path()+"/lifecycle").andExpect(jsonPath("$.registrar[0].status").value("SIMULATED"));
 }
 @Test void concurrentAcceptanceIsIdempotent() throws Exception{
  admitted();var actor=accounts.active("alice");var pool=Executors.newFixedThreadPool(2);try{var tasks=new ArrayList<Future<Map<String,Object>>>();for(int i=0;i<2;i++)tasks.add(pool.submit(()->lifecycle.accept(application,actor,Map.of("agreement","true"))));for(var task:tasks)assertTrue((Boolean)task.get(15,TimeUnit.SECONDS).get("intent"));}finally{pool.shutdownNow();}
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM admitted_students",Integer.class));assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM registrar_notifications",Integer.class));
 }
 @Test void acceptanceRequiresAdmissionAndConfiguredTuition() throws Exception {
  write("alice",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isBadRequest());admitted();db.update("UPDATE programs SET tuition_resident=NULL WHERE id=?",program);
  write("alice",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isBadRequest());assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM admitted_students",Integer.class));assertFalse(db.queryForObject("SELECT intent FROM applications WHERE id=?",Boolean.class,application));
 }
 @Test void paymentIsSimulatedScopedAndIdempotentWithStaffOnlyWaivers() throws Exception{
  write("bob",path()+"/payment",Map.of("status","SIMULATED_PAID")).andExpect(status().isForbidden());
  write("alice",path()+"/payment",Map.of("status","WAIVED")).andExpect(status().isForbidden());
  write("alice",path()+"/payment",Map.of("status","SIMULATED_PAID","card","4111111111111111")).andExpect(status().isBadRequest());
  write("alice",path()+"/payment",Map.of("status","SIMULATED_PAID")).andExpect(status().isOk()).andExpect(jsonPath("$.reference").value(org.hamcrest.Matchers.startsWith("SIM-")));
  write("alice",path()+"/payment",Map.of("status","SIMULATED_PAID")).andExpect(status().isOk());assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM application_payments",Integer.class));
 }
 @Test void privateConversationIsTwoWayAndCannotLeakIntoApplicantMessages() throws Exception {
  write("reviewer",path()+"/staff-messages",Map.of("recipient_id",String.valueOf(id("advisor")),"body","Confidential concern")).andExpect(status().isOk());
  write("advisor",path()+"/staff-messages",Map.of("recipient_id",String.valueOf(id("reviewer")),"body","Private response")).andExpect(status().isOk());
  read("reviewer",path()+"/staff-messages").andExpect(jsonPath("$.length()").value(2));read("alice",path()+"/staff-messages").andExpect(status().isForbidden());read("otherreviewer",path()+"/staff-messages").andExpect(status().isForbidden());
  assertFalse(read("alice",path()+"/messages").andReturn().getResponse().getContentAsString().contains("Confidential concern"));
  assertEquals("PREVIEW",db.queryForObject("SELECT status FROM notification_outbox LIMIT 1",String.class));
 }
 @Test void reviewerReadinessAndRemindersHonorDeadlineCompletionAndCooldown() throws Exception {
  String due=LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(3).toString();
  write("advisor",path()+"/review-ready",Map.of("due_date",due)).andExpect(status().isBadRequest());submitted();
  write("advisor",path()+"/review-ready",Map.of("due_date",due)).andExpect(status().isOk());
  read("advisor",path()+"/reviews").andExpect(jsonPath("$[0].due_date").value(due));
  write("advisor",path()+"/review-reminders",Map.of()).andExpect(jsonPath("$.queued").value(0));
  db.update("UPDATE application_reviewers SET last_notified_at=? WHERE application_id=?",java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(2))),application);
  write("advisor",path()+"/review-reminders",Map.of()).andExpect(jsonPath("$.queued").value(1));
  db.update("UPDATE application_reviewers SET last_notified_at=NULL WHERE application_id=?",application);
  write("reviewer",path()+"/reviews",Map.of("comments","Done","recommendation","RECOMMEND","review_status","COMPLETED")).andExpect(status().isOk());
  write("advisor",path()+"/review-reminders",Map.of()).andExpect(jsonPath("$.queued").value(0));
 }
 @Test void finalLetterRequiresDepartmentDecisionAndSupportsPrintingAndMailTracking() throws Exception{
  submitted();write("admin",path()+"/decision",Map.of("decision","ADMIT")).andExpect(status().isBadRequest());
  write("advisor",path()+"/department-decision",Map.of("decision","DENY")).andExpect(status().isOk());
  write("advisor",path()+"/decision",Map.of("decision","DENY")).andExpect(status().isForbidden());
  write("admin",path()+"/decision",Map.of("decision","DENY")).andExpect(status().isOk());
  read("alice",path()+"/decision-letter.txt").andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("123 Main Street")));
  read("bob",path()+"/decision-letter").andExpect(status().isForbidden());
  write("advisor",path()+"/decision-letter",Map.of("action","PRINTED")).andExpect(status().isOk());write("admin",path()+"/decision-letter",Map.of("action","MAILED")).andExpect(status().isOk());
  read("admin",path()+"/lifecycle").andExpect(jsonPath("$.letters[0].printed_at").isNotEmpty()).andExpect(jsonPath("$.letters[0].mailed_at").isNotEmpty());
  read("alice",path()+"/decision-letter").andExpect(jsonPath("$.decision").value("DENY"));
 }
 @Test void notificationOutboxRollsBackWithBusinessTransaction() {
  assertThrows(IllegalStateException.class,()->new TransactionTemplate(tx).execute(status->{notifications.queue(application,id("advisor"),"alice@example.test","TEST","Subject","Body");throw new IllegalStateException("rollback");}));
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM notification_outbox",Integer.class));
 }
 @Test void fullReportsSupportTypedFiltersProjectionAndConfidentiality() throws Exception {
  submitted();write("alice",path()+"/payment",Map.of("status","SIMULATED_PAID")).andExpect(status().isOk());
  read("advisor","/api/reports/applications?citizenship=US&education.gpa__gte=3.5&columns=id,education,payment,reference_contacts,details").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].education[0].gpa").value(3.8)).andExpect(jsonPath("$[0].payment.status").value("SIMULATED_PAID")).andExpect(jsonPath("$[0].reference_contacts.length()").value(3));
  read("admin","/api/reports/applications?unknown=foo").andExpect(status().isBadRequest());read("admin","/api/reports/applications?columns=password_hash").andExpect(status().isBadRequest());
  read("alice","/api/reports/applications").andExpect(status().isForbidden());
  String csv=read("advisor","/api/reports/applications.csv?columns=id,education,payment").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();assertTrue(csv.startsWith("id,education,payment\r\n"));assertTrue(csv.contains("University of Arizona"));
  db.update("DELETE FROM program_advisors WHERE account_id=?",id("advisor"));read("advisor","/api/reports/applications").andExpect(jsonPath("$.length()").value(0));
 }
 @Test void analyticsCountsEducationDemographicsAndIntentWithAssignmentScope() throws Exception{
  admitted();write("alice",path()+"/acceptance",Map.of("agreement","true")).andExpect(status().isOk());
  read("advisor","/api/reports/analytics?citizenship=US").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.groups.prior_ua_degree.Yes").value(1)).andExpect(jsonPath("$.groups.prior_degree.Bachelors").value(1)).andExpect(jsonPath("$.groups.intent.true").value(1));
  read("advisor","/api/reports/applications?decision=INTENT_TO_MATRICULATE").andExpect(jsonPath("$.length()").value(1));
 }
 @Test void applicationCampusAndTermAreSnapshots() throws Exception {
  var before=db.queryForMap("SELECT campus,term FROM applications WHERE id=?",application);
  db.update("UPDATE programs SET campus='Distance',term='Spring 2030' WHERE id=?",program);
  read("alice",path()).andExpect(jsonPath("$.campus").value(before.get("campus"))).andExpect(jsonPath("$.term").value(before.get("term")));
  read("alice","/api/dashboard").andExpect(jsonPath("$[0].term").value(before.get("term")));
  write("alice",path(),Map.of("term","New term")).andExpect(status().isBadRequest());
 }
 @Test void transcriptAssociationsRejectOtherApplicationsAndDeleteCleanly() throws Exception{
  long transcript=db.queryForObject("SELECT id FROM application_documents WHERE application_id=? AND document_type='TRANSCRIPT'",Long.class,application);
  write("alice",path()+"/transcripts",Map.of("education_index","0","document_id",String.valueOf(transcript))).andExpect(status().isOk());
  write("bob","/api/applications/"+otherApplication+"/transcripts",Map.of("education_index","0","document_id",String.valueOf(transcript))).andExpect(status().isBadRequest());
  mvc.perform(delete(path()+"/documents/"+transcript).with(user("alice")).with(csrf())).andExpect(status().isOk());assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM education_transcripts",Integer.class));
 }
 @Test void itManagesContactNetidApprovalAndRetirementButCannotEscalatePrivileges() throws Exception {
  var input=new LinkedHashMap<String,String>();input.putAll(Map.of("role","STUDENT","approved","true","first_name","New","last_name","Name","email","alice@example.test","phone","555","net_id","net123"));
  write("support","/api/users/"+id("alice"),input).andExpect(status().isOk());assertEquals("net123",accounts.account("alice").get("net_id"));
  input.put("role","ADMIN");write("support","/api/users/"+id("alice"),input).andExpect(status().isForbidden());
  write("support","/api/users/"+id("admin")+"/review",Map.of("decision","REJECT")).andExpect(status().isForbidden());
  write("support","/api/users/"+id("alice")+"/retire",Map.of()).andExpect(status().isOk());read("alice","/api/me").andExpect(status().isForbidden());assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM applications WHERE id=?",Integer.class,application));
 }
 @Test void supportTicketsAreOwnerScopedAndStaffResolvable() throws Exception{
  write("alice","/api/support/tickets",Map.of("body","Need help")).andExpect(status().isOk());read("bob","/api/support/tickets").andExpect(jsonPath("$.length()").value(0));
  long ticket=db.queryForObject("SELECT id FROM support_tickets",Long.class);write("support","/api/support/tickets/"+ticket,Map.of("response","Resolved")).andExpect(status().isOk());read("alice","/api/support/tickets").andExpect(jsonPath("$[0].response").value("Resolved"));
 }
 @Test void csrfProtectsAllNewMutationRoutes() throws Exception {
  for(String suffix:List.of("/payment","/review-ready","/review-reminders","/department-decision","/acceptance","/staff-messages","/decision-letter","/transcripts"))mvc.perform(post(path()+suffix).with(user("admin")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
 }
 @Test void statusEndpointEnforcesSubmissionValidationDeadlineAndTranscriptAssociation() throws Exception {
  String otherPath="/api/applications/"+otherApplication;
  write("admin",otherPath+"/status",Map.of("status","SUBMITTED")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field_errors").isArray());
  assertEquals("IN_PROCESS",db.queryForObject("SELECT status FROM applications WHERE id=?",String.class,otherApplication));
  assertNull(db.queryForObject("SELECT submitted_at FROM applications WHERE id=?",java.sql.Timestamp.class,otherApplication));
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM messages WHERE application_id=?",Integer.class,otherApplication));
  write("bob",otherPath,BackendFixtures.completeApplication()).andExpect(status().isOk());
  String docError=write("advisor",otherPath+"/status",Map.of("status","SUBMITTED")).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
  assertTrue(docError.contains("documents.TRANSCRIPT"));assertTrue(docError.contains("documents.RESUME"));
  BackendFixtures.supportingDocuments(mvc,"bob",otherApplication);
  db.update("UPDATE programs SET deadline=? WHERE id=?",LocalDate.now(ZoneId.of("America/Phoenix")).minusDays(1),program);
  write("advisor",otherPath+"/status",Map.of("status","SUBMITTED")).andExpect(status().isBadRequest());
  db.update("UPDATE programs SET deadline=? WHERE id=?",LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(60),program);
  var twoEdu=BackendFixtures.completeApplication();
  var eduList=new ArrayList<Object>((List<?>)twoEdu.get("education"));
  eduList.add(Map.of("degree","MS","university","Other U","degree_type","Masters","credits",30,"degree_start","2026-08-01","degree_received","2028-05-01","gpa",4.0));
  twoEdu.put("education",eduList);
  write("bob",otherPath,twoEdu).andExpect(status().isOk());
  write("advisor",otherPath+"/status",Map.of("status","SUBMITTED")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field_errors[0].field").value("education.0.transcript"));
  write("bob",otherPath,BackendFixtures.completeApplication()).andExpect(status().isOk());
  write("advisor",otherPath+"/status",Map.of("status","SUBMITTED")).andExpect(status().isOk());
  assertEquals("SUBMITTED",db.queryForObject("SELECT status FROM applications WHERE id=?",String.class,otherApplication));
  assertNotNull(db.queryForObject("SELECT submitted_at FROM applications WHERE id=?",java.sql.Timestamp.class,otherApplication));
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM education_transcripts WHERE application_id=?",Integer.class,otherApplication));
 }
 @Test void statusAndReviewReadyRoutesEnforceTransitionAndReadinessWorkflow() throws Exception {
  String future=LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(5).toString();
  String past=LocalDate.now(ZoneId.of("America/Phoenix")).minusDays(1).toString();
  write("admin",path()+"/status",Map.of("status","IN_REVIEW","due_date",future)).andExpect(status().isBadRequest());
  write("advisor",path()+"/review-ready",Map.of("due_date",future)).andExpect(status().isBadRequest());
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE kind='REVIEW_READY'",Integer.class));
  submitted();
  var submittedAt=db.queryForObject("SELECT submitted_at FROM applications WHERE id=?",java.sql.Timestamp.class,application);
  assertNotNull(submittedAt);
  write("alice",path()+"/submit",Map.of()).andExpect(status().isBadRequest());
  write("admin",path()+"/status",Map.of("status","IN_REVIEW")).andExpect(status().isBadRequest());
  write("admin",path()+"/status",Map.of("status","IN_REVIEW","due_date",past)).andExpect(status().isBadRequest());
  write("admin",path()+"/status",Map.of("status","IN_REVIEW","due_date","not-a-date")).andExpect(status().isBadRequest());
  db.update("UPDATE accounts SET approved=FALSE WHERE username='reviewer'");
  write("admin",path()+"/status",Map.of("status","IN_REVIEW","due_date",future)).andExpect(status().isBadRequest());
  write("advisor",path()+"/review-ready",Map.of("due_date",future)).andExpect(status().isBadRequest());
  db.update("UPDATE accounts SET approved=TRUE WHERE username='reviewer'");
  long resumeId=db.queryForObject("SELECT id FROM application_documents WHERE application_id=? AND document_type='RESUME'",Long.class,application);
  mvc.perform(delete(path()+"/documents/"+resumeId).with(user("alice")).with(csrf())).andExpect(status().isOk());
  write("advisor",path()+"/review-ready",Map.of("due_date",future)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field_errors[0].field").value("documents.RESUME"));
  mvc.perform(multipart(path()+"/documents").file(BackendFixtures.pdf("RESUME.pdf")).param("document_type","RESUME").with(user("alice")).with(csrf())).andExpect(status().isOk());
  write("admin",path()+"/status",Map.of("status","IN_REVIEW","due_date",future)).andExpect(status().isOk());
  assertEquals("IN_REVIEW",db.queryForObject("SELECT status FROM applications WHERE id=?",String.class,application));
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE kind='REVIEW_READY' AND application_id=?",Integer.class,application));
  assertEquals(future,db.queryForObject("SELECT due_date FROM application_reviewers WHERE application_id=?",java.sql.Date.class,application).toString());
  long resume2=db.queryForObject("SELECT id FROM application_documents WHERE application_id=? AND document_type='RESUME'",Long.class,application);
  mvc.perform(delete(path()+"/documents/"+resume2).with(user("alice")).with(csrf())).andExpect(status().isOk());
  write("admin",path()+"/status",Map.of("status","SUBMITTED")).andExpect(status().isBadRequest());
  mvc.perform(multipart(path()+"/documents").file(BackendFixtures.pdf("RESUME.pdf")).param("document_type","RESUME").with(user("alice")).with(csrf())).andExpect(status().isOk());
  write("admin",path()+"/status",Map.of("status","SUBMITTED")).andExpect(status().isOk());
  assertEquals(submittedAt,db.queryForObject("SELECT submitted_at FROM applications WHERE id=?",java.sql.Timestamp.class,application));
  write("admin",path()+"/status",Map.of("status","IN_PROCESS")).andExpect(status().isOk());
  assertEquals("IN_PROCESS",db.queryForObject("SELECT status FROM applications WHERE id=?",String.class,application));
  assertNull(db.queryForObject("SELECT submitted_at FROM applications WHERE id=?",java.sql.Timestamp.class,application));
  write("advisor",path()+"/department-decision",Map.of("decision","RECOMMEND")).andExpect(status().isBadRequest());
  write("admin",path()+"/decision",Map.of("decision","ADMIT")).andExpect(status().isBadRequest());
  submitted();
  assertEquals("SUBMITTED",db.queryForObject("SELECT status FROM applications WHERE id=?",String.class,application));
 }
 @Test void statusAndSubmissionRoutesRejectInvalidPayloadsFinalizedAppsAndUnauthorizedActors() throws Exception {
  String future=LocalDate.now(ZoneId.of("America/Phoenix")).plusDays(5).toString();
  write("alice",path()+"/submit",Map.of("campus","OtherCampus")).andExpect(status().isBadRequest());
  write("alice",path()+"/submit",Map.of("term","OtherTerm 2099")).andExpect(status().isBadRequest());
  write("admin",path()+"/status",Map.of("status","UNKNOWN")).andExpect(status().isBadRequest());
  write("admin",path()+"/status",Map.of("status","IN_PROCESS","extra","nope")).andExpect(status().isBadRequest());
  db.update("DELETE FROM program_advisors WHERE account_id=?",id("advisor"));
  write("advisor",path()+"/status",Map.of("status","SUBMITTED")).andExpect(status().isForbidden());
  write("advisor",path()+"/review-ready",Map.of("due_date",future)).andExpect(status().isForbidden());
  db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)",program,id("advisor"));
  for(String role:List.of("alice","reviewer","support"))write(role,path()+"/status",Map.of("status","SUBMITTED")).andExpect(status().isForbidden());
  admitted();
  write("admin",path()+"/status",Map.of("status","IN_PROCESS")).andExpect(status().isBadRequest());
  write("advisor",path()+"/review-ready",Map.of("due_date",future)).andExpect(status().isBadRequest());
  write("alice",path()+"/submit",Map.of()).andExpect(status().isBadRequest());
 }
 @Test void reportCategoriesEnforcePrecedenceExcludeDraftsAndNeverOverlap() throws Exception {
  long aliceId=id("alice"),bobId=id("bob");
  var programs=db.queryForList("SELECT id FROM programs ORDER BY id",Long.class);
  long p1=programs.get(0),p2=programs.get(1);
  for(String table:List.of("education_transcripts","application_documents","application_reviewers","applications"))db.update("DELETE FROM "+table);
  long draftId=insertApp(aliceId,p1,"IN_PROCESS","UNDECIDED","UNDECIDED",false);
  long reopenedRecommendDraftId=insertApp(bobId,p2,"IN_PROCESS","RECOMMEND","UNDECIDED",false);
  long submittedPendingId=insertApp(aliceId,p1,"SUBMITTED","UNDECIDED","UNDECIDED",false);
  long inReviewPendingId=insertApp(bobId,p2,"IN_REVIEW","UNDECIDED","UNDECIDED",false);
  long deptRecommendId=insertApp(aliceId,p1,"SUBMITTED","RECOMMEND","UNDECIDED",false);
  long deptDenyId=insertApp(bobId,p2,"IN_REVIEW","DENY","UNDECIDED",false);
  long deptDeferId=insertApp(aliceId,p1,"SUBMITTED","DEFER","UNDECIDED",false);
  long recommendThenDenyId=insertApp(bobId,p2,"SUBMITTED","RECOMMEND","DENY",false);
  long recommendThenDeferId=insertApp(aliceId,p1,"IN_REVIEW","RECOMMEND","DEFER",false);
  long denyThenAdmitId=insertApp(bobId,p2,"SUBMITTED","DENY","ADMIT",false);
  long deferThenAdmitId=insertApp(aliceId,p1,"IN_REVIEW","DEFER","ADMIT",false);
  long admittedIntentId=insertApp(bobId,p2,"SUBMITTED","RECOMMEND","ADMIT",true);

  Set<Long> statusIds=reportIds("STATUS");
  assertEquals(12,statusIds.size());
  assertEquals(statusIds,reportIds("TAILORED"));

  Set<Long> currentIds=reportIds("CURRENT");
  assertEquals(Set.of(submittedPendingId,inReviewPendingId,deptRecommendId,deptDenyId,deptDeferId,recommendThenDenyId,recommendThenDeferId,denyThenAdmitId,deferThenAdmitId,admittedIntentId),currentIds);
  assertFalse(currentIds.contains(draftId));
  assertFalse(currentIds.contains(reopenedRecommendDraftId));

  Set<Long> pendingIds=reportIds("PENDING");
  assertEquals(Set.of(submittedPendingId,inReviewPendingId),pendingIds);

  Set<Long> acceptedIds=reportIds("ACCEPTED");
  assertEquals(Set.of(deptRecommendId,denyThenAdmitId,deferThenAdmitId,admittedIntentId),acceptedIds);
  assertFalse(acceptedIds.contains(recommendThenDenyId));
  assertFalse(acceptedIds.contains(recommendThenDeferId));
  assertFalse(acceptedIds.contains(reopenedRecommendDraftId));

  Set<Long> deniedDeferredIds=reportIds("DENIED_DEFERRED");
  assertEquals(Set.of(deptDenyId,deptDeferId,recommendThenDenyId,recommendThenDeferId),deniedDeferredIds);
  assertFalse(deniedDeferredIds.contains(denyThenAdmitId));
  assertFalse(deniedDeferredIds.contains(deferThenAdmitId));

  assertTrue(Collections.disjoint(acceptedIds,deniedDeferredIds));
  assertTrue(Collections.disjoint(acceptedIds,pendingIds));
  assertTrue(Collections.disjoint(deniedDeferredIds,pendingIds));
  var union=new HashSet<Long>();union.addAll(acceptedIds);union.addAll(deniedDeferredIds);union.addAll(pendingIds);
  assertEquals(currentIds,union);

  for(String type:List.of("STATUS","TAILORED","CURRENT","ACCEPTED","DENIED_DEFERRED","PENDING")){
   String csv=read("admin","/api/reports/applications.csv?report_type="+type+"&columns=id").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
   long csvDataRows=csv.lines().skip(1).filter(line->!line.isBlank()).count();
   assertEquals(reportIds(type).size(),csvDataRows,type);
  }

  read("admin","/api/reports/applications?report_type=ACCEPTED&columns=id&limit=2&offset=1").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
  read("admin","/api/reports/applications?report_type=PENDING&columns=id&limit=1&offset=1").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(inReviewPendingId));
  read("advisor","/api/reports/applications?report_type=PENDING&columns=id").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(submittedPendingId));
 }
 private long insertApp(long accountId,long programId,String status,String departmentDecision,String decision,boolean intent){
  db.update("INSERT INTO applications(account_id,program_id,campus,term,status,department_decision,decision,intent,details) VALUES(?,?,'Main','Fall 2027',?,?,?,?,?)",accountId,programId,status,departmentDecision,decision,intent,"{}");
  return db.queryForObject("SELECT MAX(id) FROM applications",Long.class);
 }
 private Set<Long> reportIds(String type) throws Exception {
  var rows=json.readTree(read("admin","/api/reports/applications?report_type="+type+"&columns=id").andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
  var ids=new HashSet<Long>();rows.forEach(node->ids.add(node.get("id").asLong()));return ids;
 }
}
