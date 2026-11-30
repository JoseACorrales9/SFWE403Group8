package edu.arizona.gdas;
import java.util.*;
import java.security.Principal;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;
import static edu.arizona.gdas.AdmissionsService.*;
@RestController @RequestMapping("/api")
public class ApiController {
 final AdmissionsService s;final JdbcTemplate db;final ObjectMapper json;final AccessControl access;final ApplicationSearchService applicationSearch;final ApplicationValidationService validation;
 public ApiController(AdmissionsService s,JdbcTemplate db,ObjectMapper json,AccessControl access,ApplicationSearchService applicationSearch,ApplicationValidationService validation){this.s=s;this.db=db;this.json=json;this.access=access;this.applicationSearch=applicationSearch;this.validation=validation;}
 Map<String,Object> user(Principal p){return s.active(p.getName());}
 @GetMapping("/csrf") Map<String,String> csrf(CsrfToken t){return Map.of("token",t.getToken(),"header",t.getHeaderName());}
 @PostMapping("/register") void register(@RequestBody Map<String,String> m){s.register(m);}
 @PostMapping("/recover") void recover(@RequestBody Map<String,String> m){s.recover(m);}
 @GetMapping("/me") Map<String,Object> me(Principal p){return s.publicUser(user(p));}
 @PostMapping("/me/password") @Transactional void changePassword(Principal p,@RequestBody Map<String,String> m){
  var actor=user(p);
  if(actor.containsKey("invitation_id"))throw bad("Contact the inviting advisor for a new authorization code.");
  var current=db.queryForMap("SELECT password_hash FROM accounts WHERE id=? FOR UPDATE",actor.get("id"));
  if(!s.passwordEncoder().matches(m.getOrDefault("current_password",""),(String)current.get("password_hash")))throw bad("Current password is incorrect.");
  password(m.get("password"));
  db.update("UPDATE accounts SET password_hash=? WHERE id=?",s.passwordEncoder().encode(m.get("password")),actor.get("id"));
 }
 @GetMapping("/users") List<Map<String,Object>> users(Principal p){s.admin(user(p));return db.queryForList("SELECT * FROM accounts ORDER BY id").stream().map(s::publicUser).toList();}
 @PostMapping("/users/{id}/review") void reviewUser(Principal p,@PathVariable long id,@RequestBody Map<String,String> m){s.reviewAccount(p.getName(),id,m.get("decision"));}
 @GetMapping("/users/{id}/reviews") List<Map<String,Object>> reviews(Principal p,@PathVariable long id){return s.accountReviews(p.getName(),id);}
 @PostMapping("/users/{id}") @Transactional void updateUser(Principal p,@PathVariable long id,@RequestBody Map<String,String> m){
  var actor=user(p);s.admin(actor);
  String role=required(m,"role",30);if(!List.of("STUDENT","APPLICANT","ADMIN","ADVISOR","REVIEWER","IT","REFERENCE").contains(role))throw bad("Invalid role.");
  if(!"true".equals(m.get("approved"))&&!"false".equals(m.get("approved")))throw bad("Choose true or false for approved.");
  boolean approved="true".equals(m.get("approved"));
  if(actor.get("id").equals(id)&&(!approved||!role.equals("ADMIN")))throw bad("You cannot disable or demote your own administrator account.");
  s.updateApproval(p.getName(),id,approved);
  String previousRole=db.queryForObject("SELECT role FROM accounts WHERE id=?",String.class,id);
  if(!role.equals(previousRole)){
   db.update("DELETE FROM program_advisors WHERE account_id=?",id);
   db.update("DELETE FROM application_reviewers WHERE account_id=?",id);
  }
  int count=db.update("UPDATE accounts SET role=?,first_name=?,last_name=?,email=?,phone=? WHERE id=?",role,required(m,"first_name",100),required(m,"last_name",100),required(m,"email",200),required(m,"phone",40),id);
  if(count==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  if("true".equals(m.get("unlock")))db.update("UPDATE accounts SET failures=0,recovery_failures=0 WHERE id=?",id);
  if(!m.getOrDefault("password","").isBlank()){password(m.get("password"));db.update("UPDATE accounts SET password_hash=? WHERE id=?",s.passwordEncoder().encode(m.get("password")),id);}
 }
 @GetMapping("/programs") List<Map<String,Object>> programs(Principal p){return access.programs(user(p));}
 @PostMapping("/programs") @Transactional void program(Principal p,@RequestBody Map<String,String> m){
  access.editProgram(user(p),m.get("id"));String level=required(m,"level",30),campus=required(m,"campus",30);
  if(!List.of("Masters","Doctorate").contains(level)||!List.of("Main","Online","Distance").contains(campus))throw bad("Invalid level or campus.");
  var fee=new java.math.BigDecimal(required(m,"fee",12));if(fee.signum()<0)throw bad("Fee cannot be negative.");
  var args=new ArrayList<Object>(List.of(required(m,"name",200),level,required(m,"college",200),required(m,"description",4000),campus,required(m,"term",80),required(m,"requirements",4000),LocalDate.parse(required(m,"deadline",10)),fee,m.getOrDefault("questions",""),required(m,"contact",200)));
  if(m.getOrDefault("id","").isBlank())db.update("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact) VALUES(?,?,?,?,?,?,?,?,?,?,?)",args.toArray());
  else {args.add(Long.parseLong(m.get("id")));if(db.update("UPDATE programs SET name=?,level=?,college=?,description=?,campus=?,term=?,requirements=?,deadline=?,fee=?,questions=?,contact=? WHERE id=?",args.toArray())==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND);}
 }
 @GetMapping("/applications") List<Map<String,Object>> applications(Principal p){return applicationSearch.search(user(p),Map.of());}
 @GetMapping("/applications/search") List<Map<String,Object>> searchApplications(Principal p,@RequestParam Map<String,String> filters){return applicationSearch.search(user(p),filters);}
 @GetMapping("/applications/{id}") Map<String,Object> application(Principal p,@PathVariable long id){
  var result=new LinkedHashMap<>(s.application(id,user(p)));
  result.putAll(db.queryForMap("SELECT name AS program_name,level,college,campus,term,deadline,fee,requirements,questions,contact,tuition_resident,tuition_nonresident,other_requirements "
      +"FROM programs WHERE id=?",result.get("program_id")));
  return result;
 }
 @PostMapping("/applications") @Transactional Map<String,Object> createApplication(Principal p,@RequestBody Map<String,String> m){
  var u=user(p);access.requireRole(u,"STUDENT","APPLICANT");
  long program=Long.parseLong(required(m,"program_id",20));
  var rows=db.queryForList("SELECT id,deadline FROM programs WHERE id=? FOR UPDATE",program);
  if(rows.isEmpty())throw bad("Program does not exist.");
  if(((java.sql.Date)rows.get(0).get("deadline")).toLocalDate().isBefore(LocalDate.now(java.time.ZoneId.of("America/Phoenix"))))throw bad("Application deadline has passed.");
  var existing=db.queryForList("SELECT id FROM applications WHERE account_id=? AND program_id=? AND decision='UNDECIDED' "
      +"AND status IN ('IN_PROCESS','SUBMITTED','IN_REVIEW') ORDER BY id DESC LIMIT 1",Long.class,u.get("id"),program);
  if(!existing.isEmpty())return Map.of("id",existing.get(0),"existing",true);
  db.update("INSERT INTO applications(account_id,program_id) VALUES(?,?)",u.get("id"),program);
  Long id=db.queryForObject("SELECT MAX(id) FROM applications WHERE account_id=? AND program_id=?",Long.class,u.get("id"),program);
  return Map.of("id",id,"existing",false);
 }
 @PostMapping("/applications/{id}") @Transactional void save(Principal p,@PathVariable long id,@RequestBody Map<String,Object> m) throws com.fasterxml.jackson.core.JsonProcessingException {
  var a=access.editApplication(id,user(p));if(!"UNDECIDED".equals(a.get("decision")))throw bad("Application has a final decision.");
  validation.serialize(m);
  var fields=json.readValue((String)a.get("details"),new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String,Object>>(){});
  fields.putAll(m);
  String details=validation.serialize(fields);
  db.update("UPDATE applications SET details=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",details,id);
 }
}
