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
 final AdmissionsService s;final JdbcTemplate db;final ObjectMapper json;final AccessControl access;
 public ApiController(AdmissionsService s,JdbcTemplate db,ObjectMapper json,AccessControl access){this.s=s;this.db=db;this.json=json;this.access=access;}
 Map<String,Object> user(Principal p){return s.active(p.getName());}
 @GetMapping("/csrf") Map<String,String> csrf(CsrfToken t){return Map.of("token",t.getToken(),"header",t.getHeaderName());}
 @PostMapping("/register") void register(@RequestBody Map<String,String> m){s.register(m);}
 @PostMapping("/recover") void recover(@RequestBody Map<String,String> m){s.recover(m);}
 @GetMapping("/me") Map<String,Object> me(Principal p){return s.publicUser(user(p));}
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
 @GetMapping("/applications") List<Map<String,Object>> applications(Principal p){return access.applications(user(p));}
 @GetMapping("/applications/{id}") Map<String,Object> application(Principal p,@PathVariable long id){return s.application(id,user(p));}
 @PostMapping("/applications") @Transactional void createApplication(Principal p,@RequestBody Map<String,String> m){
  var u=user(p);access.requireRole(u,"STUDENT","APPLICANT");
  long program=Long.parseLong(required(m,"program_id",20));
  var rows=db.queryForList("SELECT * FROM programs WHERE id=?",program);if(rows.isEmpty())throw bad("Program does not exist.");
  if(((java.sql.Date)rows.get(0).get("deadline")).toLocalDate().isBefore(LocalDate.now()))throw bad("Application deadline has passed.");
  db.update("INSERT INTO applications(account_id,program_id) VALUES(?,?)",u.get("id"),program);
 }
 @PostMapping("/applications/{id}") @Transactional void save(Principal p,@PathVariable long id,@RequestBody Map<String,String> m) throws Exception {
  var a=access.editApplication(id,user(p));if(!"UNDECIDED".equals(a.get("decision")))throw bad("Application has a final decision.");
  if(m.size()>50||m.values().stream().anyMatch(v->v==null||v.length()>4000))throw bad("Application field too long.");
  String details=json.writeValueAsString(m);if(details.length()>20000)throw bad("Application is too large.");
  db.update("UPDATE applications SET details=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",details,id);
 }
 @GetMapping("/applications/{id}/messages") List<Map<String,Object>> messages(Principal p,@PathVariable long id){s.application(id,user(p));return db.queryForList("SELECT * FROM messages WHERE application_id=? ORDER BY id",id);}
 @PostMapping("/applications/{id}/invitations") Map<String,String> invite(Principal p,@PathVariable long id,@RequestBody Map<String,String> m){return Map.of("token",s.invite(id,user(p),m.get("email")),"delivery","SIMULATED","expires","7 days");}
}
