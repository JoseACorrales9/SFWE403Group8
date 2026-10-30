package edu.arizona.gdas;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static edu.arizona.gdas.AdmissionsService.*;

@Service
public class WorkflowService {
 private static final String STATUS = "status";
 private static final String DECISION = "decision";
 private static final String PROGRAM_ID = "program_id";
 private static final String APPLICATION_COUNT = "application_count";
 private final JdbcTemplate db;
 private final AccessControl access;
 private final ApplicationSearchService applicationSearch;
 public WorkflowService(JdbcTemplate db,AccessControl access,ApplicationSearchService applicationSearch){this.db=db;this.access=access;this.applicationSearch=applicationSearch;}

 @Transactional public void profile(Map<String,Object> actor,Map<String,String> input){
  access.requireRole(actor,"STUDENT","APPLICANT");
  if(!Set.of("first_name","last_name","email","phone","net_id").containsAll(input.keySet()))throw bad("Only your contact information can be changed here.");
  String email=required(input,"email",200);
  if(!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw bad("Provide a valid email.");
  String netId=Objects.toString(input.get("net_id"),"").trim();if(netId.length()>80)throw bad("NetID is too long.");
  db.update("UPDATE accounts SET first_name=?,last_name=?,email=?,phone=?,net_id=? WHERE id=?",required(input,"first_name",100),required(input,"last_name",100),email,required(input,"phone",40),netId,actor.get("id"));
 }
 public List<Map<String,Object>> reviews(Map<String,Object> actor,long id){
  access.requireRole(actor,"ADMIN","ADVISOR","REVIEWER");access.application(id,actor);
  if("REVIEWER".equals(actor.get("role")))return db.queryForList("SELECT * FROM application_reviews WHERE application_id=? AND reviewer_id=?",id,actor.get("id"));
  return db.queryForList("SELECT ar.account_id AS reviewer_id,a.username,r.comments,r.recommendation,COALESCE(r.review_status,'NOT_STARTED') AS review_status,r.updated_at FROM application_reviewers ar JOIN accounts a ON a.id=ar.account_id LEFT JOIN application_reviews r ON r.application_id=ar.application_id AND r.reviewer_id=ar.account_id WHERE ar.application_id=? ORDER BY ar.account_id",id);
 }
 private void undecided(long id){
  String decision=db.queryForObject("SELECT decision FROM applications WHERE id=? FOR UPDATE",String.class,id);
  if(!"UNDECIDED".equals(decision))throw bad("Application has a final decision.");
 }
 @Transactional public void review(Map<String,Object> actor,long id,Map<String,String> input){
  access.requireRole(actor,"REVIEWER");access.application(id,actor);undecided(id);
  if(!Set.of("comments","recommendation","review_status").containsAll(input.keySet()))throw bad("Only review fields can be changed here.");
  String comments=required(input,"comments",4000),recommendation=required(input,"recommendation",20),status=required(input,"review_status",20);
  if(!List.of("RECOMMEND","DO_NOT_RECOMMEND","DEFER").contains(recommendation)||!List.of("IN_PROGRESS","COMPLETED").contains(status))throw bad("Invalid review recommendation or status.");
  db.update("MERGE INTO application_reviews(application_id,reviewer_id,comments,recommendation,review_status,updated_at) KEY(application_id,reviewer_id) VALUES(?,?,?,?,?,CURRENT_TIMESTAMP)",id,actor.get("id"),comments,recommendation,status);
 }
 @Transactional public void communicate(Map<String,Object> actor,long id,Map<String,String> input){
  access.requireRole(actor,"ADMIN","ADVISOR");access.application(id,actor);
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,required(input,"body",2000));
 }
 @Transactional public void status(Map<String,Object> actor,long id,Map<String,String> input){
  access.requireRole(actor,"ADMIN");access.application(id,actor);undecided(id);
  String status=required(input,STATUS,30);
  if(!ApplicationTerminology.STATES.containsKey(status))throw bad("Invalid application status.");
  db.update("UPDATE applications SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",status,id);
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,"Application status updated to "+ApplicationTerminology.stateLabel(status)+" by "+actor.get("username")+".");
 }
 @Transactional public void decision(Map<String,Object> actor,long id,Map<String,String> input){
  access.requireRole(actor,"ADMIN");access.application(id,actor);undecided(id);
  String decision=required(input,DECISION,30);
  if(!ApplicationTerminology.DECISIONS.containsKey(decision)||"UNDECIDED".equals(decision))throw bad("Invalid final admission decision.");
  db.update("UPDATE applications SET decision=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",decision,id);
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,"Final admission decision: "+ApplicationTerminology.decisionLabel(decision)+". Recorded by "+actor.get("username")+".");
 }
 public List<Map<String,Object>> reports(Map<String,Object> actor){
  access.requireRole(actor,"ADMIN");
  Map<String,Map<String,Object>> grouped = new LinkedHashMap<>();
  for (Map<String,Object> application : applicationSearch.search(actor, Map.of())) {
   String key = application.get(PROGRAM_ID) + "|" + application.get(STATUS) + "|" + application.get(DECISION);
   Map<String,Object> row = grouped.computeIfAbsent(key, ignored -> {
    Map<String,Object> value = new LinkedHashMap<>();
    value.put(PROGRAM_ID, application.get(PROGRAM_ID));
    value.put("name", application.get("program_name"));
    value.put(STATUS, application.get(STATUS));
    value.put(DECISION, application.get(DECISION));
    value.put(APPLICATION_COUNT, 0L);
    return value;
   });
   row.put(APPLICATION_COUNT, ((Number) row.get(APPLICATION_COUNT)).longValue() + 1L);
  }
  return new ArrayList<>(grouped.values());
 }

 public List<Map<String,Object>> applicationReport(Map<String,Object> actor, Map<String,String> filters){
  access.requireRole(actor,"ADMIN");
  String reportType=Objects.toString(filters.get("report_type"),"STATUS");
  if(!List.of("CURRENT","STATUS").contains(reportType))throw bad("Choose CURRENT or STATUS for the report type.");
  List<Map<String,Object>> rows=applicationSearch.search(actor, filters);
  if("CURRENT".equals(reportType))rows.removeIf(row->"IN_PROCESS".equals(row.get(STATUS)));
  return rows;
 }

 public String applicationReportCsv(Map<String,Object> actor, Map<String,String> filters){
  List<Map<String,Object>> rows = applicationReport(actor, filters);
  List<String> columns = List.of("id","applicant_name","program_name","gender","residence","campus","term",STATUS,DECISION,"updated_at","submitted_at");
  StringBuilder csv = new StringBuilder(String.join(",", columns)).append("\r\n");
  for (Map<String,Object> row : rows){
   for (int i=0;i<columns.size();i++){
    if(i>0)csv.append(',');
    csv.append(csvCell(row.get(columns.get(i))));
   }
   csv.append("\r\n");
  }
  return csv.toString();
 }

 private static String csvCell(Object value){
  String text = Objects.toString(value, "");
  if (text.matches("^[\\s]*[=+@-].*")) text = "'" + text;
  return "\"" + text.replace("\"", "\"\"") + "\"";
 }
}
