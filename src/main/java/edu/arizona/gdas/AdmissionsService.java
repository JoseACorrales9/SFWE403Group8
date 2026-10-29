package edu.arizona.gdas;
import java.util.*;
import java.time.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
@Service
public class AdmissionsService {
 final JdbcTemplate db; final PasswordEncoder encoder;
 public AdmissionsService(JdbcTemplate db,PasswordEncoder encoder){this.db=db;this.encoder=encoder;}
 public JdbcTemplate database(){return db;}
 public PasswordEncoder passwordEncoder(){return encoder;}
 public static String required(Map<String,String> m,String k,int max){
  String v=m.getOrDefault(k,"").trim();
  if(v.isEmpty()||v.length()>max) throw bad("Provide a valid "+k+" (maximum "+max+" characters)."); return v;
 }
 static ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 static void password(String p){if(p==null||p.length()<12||p.getBytes(StandardCharsets.UTF_8).length>72)throw bad("Password must be at least 12 characters and at most 72 UTF-8 bytes.");}
 @Transactional public void register(Map<String,String> m){
  String user=required(m,"username",80).toLowerCase(Locale.ROOT);
  if(!user.matches("[a-z0-9._-]{3,80}"))throw bad("Username must contain 3–80 letters, digits, dots, underscores or hyphens.");
  password(m.get("password")); String email=required(m,"email",200);
  if(!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw bad("Provide a valid email.");
  String q1=required(m,"question1",200),q2=required(m,"question2",200);
  if(q1.equalsIgnoreCase(q2))throw bad("Choose two different security questions.");
  db.update("INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,net_id,question1,answer1,question2,answer2) VALUES(?,?,?,?,?,?,?,?,?,?,?)",user,encoder.encode(m.get("password")),required(m,"first_name",100),required(m,"last_name",100),email,required(m,"phone",40),m.getOrDefault("net_id",""),q1,encoder.encode(required(m,"answer1",72).toLowerCase(Locale.ROOT)),q2,encoder.encode(required(m,"answer2",72).toLowerCase(Locale.ROOT)));
 }
 public Map<String,Object> account(String name){
  var rows=db.queryForList("SELECT * FROM accounts WHERE username=?",name);
  if(rows.isEmpty())throw new BadCredentialsException("Account unavailable"); return rows.get(0);
 }
 // Synchronization makes the five-attempt counter atomic in this single-instance course deployment.
 public synchronized Map<String,Object> authenticate(String name,String pass){
  var u=account(name.toLowerCase(Locale.ROOT));
  if(!(Boolean)u.get("approved")||(Integer)u.get("failures")>=5)throw new BadCredentialsException("Account unavailable");
  if(!encoder.matches(pass,(String)u.get("password_hash"))){db.update("UPDATE accounts SET failures=failures+1 WHERE id=?",u.get("id"));throw new BadCredentialsException("Account unavailable");}
  db.update("UPDATE accounts SET failures=0 WHERE id=?",u.get("id"));return u;
 }
 public Map<String,Object> active(String name){var u=account(name);if(!(Boolean)u.get("approved")||(Integer)u.get("failures")>=5)throw new ResponseStatusException(HttpStatus.FORBIDDEN);return u;}
 public void admin(Map<String,Object> u){if(!"ADMIN".equals(u.get("role")))throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
 public Map<String,Object> publicUser(Map<String,Object> u){var copy=new LinkedHashMap<>(u);for(String s:List.of("password_hash","answer1","answer2"))copy.remove(s);copy.put("approval_status",approvalStatus(u));return copy;}
 private String approvalStatus(Map<String,Object> u){
  if(Boolean.TRUE.equals(u.get("approved")))return "APPROVED";
  var decisions=db.queryForList("SELECT decision FROM account_reviews WHERE account_id=? ORDER BY id DESC LIMIT 1",String.class,u.get("id"));
  return !decisions.isEmpty()&&"REJECT".equals(decisions.get(0))?"REJECTED":"PENDING";
 }
 private Map<String,Object> accountForReview(long id){
  var rows=db.queryForList("SELECT * FROM accounts WHERE id=? FOR UPDATE",id);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  return rows.get(0);
 }
 // Both entry points lock the account and commit its access flag and audit record together.
 @Transactional public void reviewAccount(String administrator,long id,String decision){
  var actor=active(administrator);admin(actor);
  if(!List.of("APPROVE","REJECT").contains(decision==null?"":decision))throw bad("Choose APPROVE or REJECT.");
  recordReview(actor,accountForReview(id),decision);
 }
 @Transactional public void updateApproval(String administrator,long id,boolean approved){
  var actor=active(administrator);admin(actor);var target=accountForReview(id);
  if(approved!=(Boolean)target.get("approved"))recordReview(actor,target,approved?"APPROVE":"REJECT");
 }
 private void recordReview(Map<String,Object> actor,Map<String,Object> target,String decision){
  boolean approved="APPROVE".equals(decision);
  if(actor.get("id").equals(target.get("id"))&&!approved)throw bad("You cannot disable your own administrator account.");
  String status=approvalStatus(target);
  if((approved&&"APPROVED".equals(status))||(!approved&&"REJECTED".equals(status)))return;
  db.update("UPDATE accounts SET approved=? WHERE id=?",approved,target.get("id"));
  db.update("INSERT INTO account_reviews(account_id,administrator_id,decision) VALUES(?,?,?)",target.get("id"),actor.get("id"),decision);
 }
 public List<Map<String,Object>> accountReviews(String administrator,long id){
  admin(active(administrator));
  if(db.queryForObject("SELECT COUNT(*) FROM accounts WHERE id=?",Integer.class,id)==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  return db.queryForList("SELECT r.id,r.account_id,r.administrator_id,a.username AS administrator,r.decision,r.created_at FROM account_reviews r JOIN accounts a ON a.id=r.administrator_id WHERE r.account_id=? ORDER BY r.id DESC",id);
 }
 public synchronized void recover(Map<String,String> m){
  password(m.get("password"));
  Map<String,Object> u;try{u=account(required(m,"username",80).toLowerCase(Locale.ROOT));}catch(BadCredentialsException e){throw bad("Recovery failed. Contact an administrator.");}
  boolean ok=(Integer)u.get("recovery_failures")<5 && encoder.matches(m.getOrDefault("answer1","").trim().toLowerCase(Locale.ROOT),(String)u.get("answer1")) && encoder.matches(m.getOrDefault("answer2","").trim().toLowerCase(Locale.ROOT),(String)u.get("answer2"));
  if(!ok){db.update("UPDATE accounts SET recovery_failures=recovery_failures+1 WHERE id=?",u.get("id"));throw bad("Recovery failed. Contact an administrator.");}
  db.update("UPDATE accounts SET password_hash=?,failures=0,recovery_failures=0 WHERE id=?",encoder.encode(m.get("password")),u.get("id"));
 }
 public Map<String,Object> application(long id,Map<String,Object> u){
  var rows=db.queryForList("SELECT * FROM applications WHERE id=?",id);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  var a=rows.get(0);if(!"ADMIN".equals(u.get("role"))&&!a.get("account_id").equals(u.get("id")))throw new ResponseStatusException(HttpStatus.FORBIDDEN);return a;
 }
 public static String digest(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 @Transactional public String invite(long id,Map<String,Object> u,String email){
  application(id,u);if(email==null||!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")||email.length()>200)throw bad("Provide a valid referee email.");
  byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  db.update("INSERT INTO invitations(application_id,email,token_hash,expires_at) VALUES(?,?,?,?)",id,email,digest(token),java.sql.Timestamp.valueOf(LocalDateTime.now().plusDays(7)));
  db.update("INSERT INTO messages(application_id,body) VALUES(?,?)",id,"Recommendation invitation created for "+email+". Local simulation: email not sent.");return token;
 }
}
