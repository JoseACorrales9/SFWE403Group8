package edu.arizona.gdas;

import java.security.Principal;
import java.time.LocalDate;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Finalizes an applicant's previously saved draft after server-side checks. */
@RestController
@RequestMapping("/api/applications")
public class ApplicationSubmissionController {
 private final AdmissionsService admissions;
 private final AccessControl access;
 private final JdbcTemplate db;
 private final ObjectMapper json;

 public ApplicationSubmissionController(AdmissionsService admissions,AccessControl access,JdbcTemplate db,ObjectMapper json){
  this.admissions=admissions;this.access=access;this.db=db;this.json=json;
 }

 @PostMapping("/{id}/submit")
 @Transactional
 public Map<String,String> submit(Principal principal,@PathVariable long id) throws Exception {
  var user=admissions.active(principal.getName());
  access.requireRole(user,"STUDENT","APPLICANT");
  var application=access.application(id,user);
  if(!"UNDECIDED".equals(application.get("decision")))throw bad("This application already has a final decision.");
  if(!"IN_PROCESS".equals(application.get("status")))throw bad("Only draft applications can be submitted.");
  var program=db.queryForMap("SELECT deadline FROM programs WHERE id=?",application.get("program_id"));
  if(((java.sql.Date)program.get("deadline")).toLocalDate().isBefore(LocalDate.now()))throw bad("This application's deadline has passed.");
  Map<?,?> fields=json.readValue((String)application.get("details"),Map.class);
  for(String key:new String[]{"full_name","email","mailing_address","phone","degree","university","statement","references"}){
   Object value=fields.get(key);
   if(!(value instanceof String text)||text.isBlank())throw bad("Complete the required application field: "+key.replace('_',' ')+".");
  }
  String email=(String)fields.get("email");
  if(!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw bad("Enter a valid email address.");
  // References are entered as separate lines in the existing draft form.
  long referenceCount=((String)fields.get("references")).lines().filter(line->!line.isBlank()).count();
  if(referenceCount<3)throw bad("Provide at least three references, one per line.");
  int updated=db.update("UPDATE applications SET status='SUBMITTED',submitted_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP WHERE id=? AND account_id=? AND status='IN_PROCESS' AND decision='UNDECIDED'",id,user.get("id"));
  if(updated!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"The application changed before submission. Refresh and try again.");
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,"Application submitted. Your information is now available for review.");
  return Map.of("status","SUBMITTED","message","Application submitted successfully.");
 }
 private ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
}
