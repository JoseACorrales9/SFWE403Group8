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
 final AdmissionsService s;final JdbcTemplate db;final ObjectMapper json;final ProgramService programs;
 public ApiController(AdmissionsService s,JdbcTemplate db,ObjectMapper json,ProgramService programs){this.s=s;this.db=db;this.json=json;this.programs=programs;}
 Map<String,Object> user(Principal p){return s.active(p.getName());}
 @GetMapping("/csrf") Map<String,String> csrf(CsrfToken t){return Map.of("token",t.getToken(),"header",t.getHeaderName());}
 @PostMapping("/register") void register(@RequestBody Map<String,String> m){s.register(m);}
 @PostMapping("/recover") void recover(@RequestBody Map<String,String> m){s.recover(m);}
 @GetMapping("/me") Map<String,Object> me(Principal p){return s.publicUser(user(p));}
 @GetMapping("/users") List<Map<String,Object>> users(Principal p){s.admin(user(p));return db.queryForList("SELECT * FROM accounts ORDER BY id").stream().map(s::publicUser).toList();}
 @PostMapping("/users/{id}") @Transactional void updateUser(Principal p,@PathVariable long id,@RequestBody Map<String,String> m){
  var actor=user(p);s.admin(actor);
  String role=required(m,"role",30);if(!List.of("APPLICANT","ADMIN","ADVISOR","REVIEWER","IT","REFERENCE").contains(role))throw bad("Invalid role.");
  boolean approved="true".equals(m.get("approved"));
  if(actor.get("id").equals(id)&&(!approved||!role.equals("ADMIN")))throw bad("You cannot disable or demote your own administrator account.");
  int count=db.update("UPDATE accounts SET role=?,approved=?,first_name=?,last_name=?,email=?,phone=? WHERE id=?",role,approved,required(m,"first_name",100),required(m,"last_name",100),required(m,"email",200),required(m,"phone",40),id);
  if(count==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  if(!"ADVISOR".equals(role)){db.update("DELETE FROM advisor_colleges WHERE account_id=?",id);db.update("DELETE FROM program_advisors WHERE account_id=?",id);}
  if("true".equals(m.get("unlock")))db.update("UPDATE accounts SET failures=0,recovery_failures=0 WHERE id=?",id);
  if(!m.getOrDefault("password","").isBlank()){password(m.get("password"));db.update("UPDATE accounts SET password_hash=? WHERE id=?",s.passwordEncoder().encode(m.get("password")),id);}
 }
 @GetMapping("/programs") List<Map<String,Object>> programs(Principal p){return programs.catalog(user(p));}
 @GetMapping("/program-access") Map<String,Object> programAccess(Principal p){return programs.access(user(p));}
 @GetMapping("/users/{id}/program-access") Map<String,Object> programAccess(Principal p,@PathVariable long id){
  s.admin(user(p));return Map.of("colleges",programs.colleges(id),"program_ids",programs.assignments(id));
 }
 @PostMapping("/users/{id}/program-access") void programAccess(Principal p,@PathVariable long id,@RequestBody ProgramService.AccessInput input){
  s.admin(user(p));programs.setAccess(id,input);
 }
 @PostMapping("/programs") Map<String,Object> program(Principal p,@RequestBody ProgramService.ProgramInput input){return programs.save(user(p),input);}
 @GetMapping("/applications") List<Map<String,Object>> applications(Principal p){var u=user(p);if("ADMIN".equals(u.get("role")))return db.queryForList("SELECT * FROM applications ORDER BY id");return db.queryForList("SELECT * FROM applications WHERE account_id=? ORDER BY id",u.get("id"));}
 @PostMapping("/applications") @Transactional void createApplication(Principal p,@RequestBody Map<String,String> m){
  var u=user(p);if(!"APPLICANT".equals(u.get("role")))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  long program=Long.parseLong(required(m,"program_id",20));
  var rows=db.queryForList("SELECT * FROM programs WHERE id=?",program);if(rows.isEmpty())throw bad("Program does not exist.");
  if(((java.sql.Date)rows.get(0).get("deadline")).toLocalDate().isBefore(LocalDate.now()))throw bad("Application deadline has passed.");
  var available=programs.offerings(program);
  String campus=m.getOrDefault("campus",""),term=m.getOrDefault("term","");
  if(campus.isBlank()&&term.isBlank()&&available.size()==1){campus=available.get(0).campus();term=available.get(0).term();}
  if(!available.contains(new ProgramService.Offering(campus,term)))throw bad("Choose an offered campus and term.");
  db.update("INSERT INTO applications(account_id,program_id,campus,term) VALUES(?,?,?,?)",u.get("id"),program,campus,term);
 }
 @PostMapping("/applications/{id}") @Transactional void save(Principal p,@PathVariable long id,@RequestBody Map<String,String> m) throws Exception {
  var a=s.application(id,user(p));if(!"UNDECIDED".equals(a.get("decision")))throw bad("Application has a final decision.");
  if(m.size()>50||m.values().stream().anyMatch(v->v==null||v.length()>4000))throw bad("Application field too long.");
  String details=json.writeValueAsString(m);if(details.length()>20000)throw bad("Application is too large.");
  db.update("UPDATE applications SET details=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",details,id);
 }
 @GetMapping("/applications/{id}/messages") List<Map<String,Object>> messages(Principal p,@PathVariable long id){s.application(id,user(p));return db.queryForList("SELECT * FROM messages WHERE application_id=? ORDER BY id",id);}
 @PostMapping("/applications/{id}/invitations") Map<String,String> invite(Principal p,@PathVariable long id,@RequestBody Map<String,String> m){return Map.of("token",s.invite(id,user(p),m.get("email")),"delivery","SIMULATED","expires","7 days");}
}
