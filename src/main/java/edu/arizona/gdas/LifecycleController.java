package edu.arizona.gdas;
import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static edu.arizona.gdas.AdmissionsService.*;

@RestController @RequestMapping("/api")
public class LifecycleController {
 private final AdmissionsService admissions;private final LifecycleService service;private final AccessControl access;private final ApplicationSearchService search;private final NotificationService mail;private final JdbcTemplate db;
 public LifecycleController(AdmissionsService admissions,LifecycleService service,AccessControl access,ApplicationSearchService search,NotificationService mail,JdbcTemplate db){this.admissions=admissions;this.service=service;this.access=access;this.search=search;this.mail=mail;this.db=db;}
 Map<String,Object> actor(Principal p){return admissions.active(p.getName());}
 @GetMapping("/applications/{id}/lifecycle") Map<String,Object> summary(Principal p,@PathVariable long id){return service.summary(id,actor(p));}
 @PostMapping("/applications/{id}/payment") Map<String,Object> payment(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){return service.payment(id,actor(p),input);}
 @PostMapping("/applications/{id}/transcripts") void transcript(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){service.associate(id,actor(p),input);}
 @PostMapping("/applications/{id}/review-ready") void ready(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){service.ready(id,actor(p),input);}
 @PostMapping("/applications/{id}/review-reminders") Map<String,Object> remind(Principal p,@PathVariable long id){return service.remind(id,actor(p));}
 @PostMapping("/applications/{id}/department-decision") void department(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){service.department(id,actor(p),input);}
 @PostMapping("/applications/{id}/acceptance") Map<String,Object> accept(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){return service.accept(id,actor(p),input);}
 @GetMapping("/applications/{id}/decision-letter") Map<String,Object> letter(Principal p,@PathVariable long id){return service.letter(id,actor(p));}
 @GetMapping(value="/applications/{id}/decision-letter.txt",produces="text/plain;charset=UTF-8") ResponseEntity<String> letterText(Principal p,@PathVariable long id){return ResponseEntity.ok().header("Content-Disposition","attachment; filename=\"decision-letter-"+id+".txt\"").body(service.letter(id,actor(p)).get("body").toString());}
 @PostMapping("/applications/{id}/decision-letter") void letterAction(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){service.letterAction(id,actor(p),input.get("action"));}
 @GetMapping("/applications/{id}/staff-messages") List<Map<String,Object>> conversation(Principal p,@PathVariable long id){return service.conversation(id,actor(p));}
 @GetMapping("/applications/{id}/staff-contacts") List<Map<String,Object>> contacts(Principal p,@PathVariable long id){return service.staffContacts(id,actor(p));}
 @PostMapping("/applications/{id}/staff-messages") void send(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){service.staffMessage(id,actor(p),input);}
 @PostMapping("/applications/{id}/notifications/{notificationId}/retry") void retry(Principal p,@PathVariable long id,@PathVariable long notificationId){service.staff(id,actor(p));mail.retry(id,notificationId);}
 @GetMapping("/reports/fields") List<String> reportFields(Principal p){access.requireRole(actor(p),"ADMIN","ADVISOR");return ApplicationSearchService.REPORT_FIELDS;}
 @GetMapping("/reports/analytics") Map<String,Object> analytics(Principal p,@RequestParam Map<String,String> filters){return search.analytics(actor(p),filters);}
 @GetMapping("/help") Map<String,Object> help(Principal p){actor(p);return Map.of("applicant","Create an account, wait for approval, select a program, complete personal, education and reference records, upload files, save and submit. Use Admission and payment to record a simulated fee and accept an admission offer.","staff","Administrators approve accounts and assign staff. Advisors edit assigned applications, request information and letters, start review with a deadline and submit a department decision. The College administrator records the final decision and prints/mails the formal letter.","privacy","Reference letters, reviews and staff conversations are confidential. Use fictional information in this course prototype. Payment and Registrar workflows are simulations.","support","Open a support ticket here. IT or administrators can respond and unlock accounts.");}
 @GetMapping("/support/tickets") List<Map<String,Object>> tickets(Principal p){var a=actor(p);return List.of("ADMIN","IT").contains(a.get("role"))?db.queryForList("SELECT * FROM support_tickets ORDER BY id DESC"):db.queryForList("SELECT * FROM support_tickets WHERE account_id=? ORDER BY id DESC",a.get("id"));}
 @PostMapping("/support/tickets") void ticket(Principal p,@RequestBody Map<String,String> input){db.update("INSERT INTO support_tickets(account_id,body) VALUES(?,?)",actor(p).get("id"),required(input,"body",2000));}
 @PostMapping("/support/tickets/{id}") void respond(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){access.requireRole(actor(p),"ADMIN","IT");if(db.update("UPDATE support_tickets SET response=?,status='RESOLVED' WHERE id=?",required(input,"response",2000),id)!=1)throw bad("Ticket does not exist.");}
 @PostMapping("/users/{id}/retire") @Transactional void retire(Principal p,@PathVariable long id){var a=actor(p);access.requireRole(a,"ADMIN","IT");var target=db.queryForMap("SELECT * FROM accounts WHERE id=? FOR UPDATE",id);if(a.get("id").equals(id))throw bad("You cannot retire your own account.");if("IT".equals(a.get("role"))&&List.of("ADMIN","IT").contains(target.get("role")))throw bad("An administrator must retire privileged accounts.");if("ADMIN".equals(target.get("role"))&&db.queryForObject("SELECT COUNT(*) FROM accounts WHERE role='ADMIN' AND approved=TRUE",Integer.class)<=1)throw bad("Keep an active administrator.");admissions.reviewAccount(p.getName(),id,"REJECT");}
}
