package edu.arizona.gdas;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static edu.arizona.gdas.AdmissionsService.*;

@Service
public class WorkflowService {
 private final JdbcTemplate db;
 private final AccessControl access;
 public WorkflowService(JdbcTemplate db,AccessControl access){this.db=db;this.access=access;}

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
  String status=required(input,"status",30);
  if(!ApplicationTerminology.STATES.containsKey(status))throw bad("Invalid application status.");
  db.update("UPDATE applications SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",status,id);
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,"Application status updated to "+ApplicationTerminology.stateLabel(status)+" by "+actor.get("username")+".");
 }
 @Transactional public void decision(Map<String,Object> actor,long id,Map<String,String> input){
  access.requireRole(actor,"ADMIN");access.application(id,actor);undecided(id);
  String decision=required(input,"decision",30);
  if(!ApplicationTerminology.DECISIONS.containsKey(decision)||"UNDECIDED".equals(decision))throw bad("Invalid final admission decision.");
  db.update("UPDATE applications SET decision=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",decision,id);
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,"Final admission decision: "+ApplicationTerminology.decisionLabel(decision)+". Recorded by "+actor.get("username")+".");
 }
 public List<Map<String,Object>> reports(Map<String,Object> actor){
  access.requireRole(actor,"ADMIN");
  return db.queryForList("SELECT p.id AS program_id,p.name,a.status,a.decision,COUNT(a.id) AS application_count FROM programs p LEFT JOIN applications a ON a.program_id=p.id GROUP BY p.id,p.name,a.status,a.decision ORDER BY p.name,a.status,a.decision");
 }
}
