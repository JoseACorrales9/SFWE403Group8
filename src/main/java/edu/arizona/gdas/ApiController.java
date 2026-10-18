package edu.arizona.gdas;

import static edu.arizona.gdas.AdmissionsService.*;

import java.security.Principal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ApiController {
  private final AdmissionsService accounts;
  private final JdbcTemplate db;
  private final ProgramService programs;
  private final SessionTracker sessions;

  public ApiController(
      AdmissionsService accounts,
      JdbcTemplate db,
      ProgramService programs,
      SessionTracker sessions) {
    this.accounts = accounts;
    this.db = db;
    this.programs = programs;
    this.sessions = sessions;
  }

  private Map<String, Object> actor(Principal p) {
    return accounts.active(p.getName());
  }

  @GetMapping("/csrf")
  Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken(), "header", token.getHeaderName());
  }

  @PostMapping("/register")
  void register(@RequestBody Map<String, String> body) {
    accounts.register(body);
  }

  @PostMapping("/recover")
  void recover(@RequestBody Map<String, String> body) {
    accounts.recover(body);
  }

  @GetMapping("/me")
  Map<String, Object> me(Principal p) {
    return accounts.publicUser(actor(p));
  }

  @GetMapping("/users")
  List<Map<String, Object>> users(Principal p) {
    accounts.admin(actor(p));
    return db.queryForList("SELECT * FROM accounts ORDER BY id").stream()
        .map(accounts::publicUser)
        .toList();
  }

  @PostMapping("/users/{id}")
  @Transactional
  void updateUser(Principal p, @PathVariable long id, @RequestBody Map<String, String> body) {
    var current = actor(p);
    accounts.admin(current);
    var rows = db.queryForList("SELECT * FROM accounts WHERE id=?", id);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var old = rows.get(0);
    String role = required(body, "role", 30);
    boolean approved = "true".equals(body.get("approved"));
    if (!List.of("APPLICANT", "ADMIN", "ADVISOR", "REVIEWER", "IT", "REFERENCE").contains(role))
      throw bad("Invalid role.");
    if (current.get("id").equals(id) && (!approved || !role.equals("ADMIN")))
      throw bad("You cannot disable or demote your own administrator account.");
    if (body.getOrDefault("net_id", "").length() > 80) throw bad("NetID is too long.");
    String email = required(body, "email", 200);
    if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) throw bad("Invalid email.");
    if (!body.getOrDefault("password", "").isBlank()) password(body.get("password"));
    db.update(
        "UPDATE accounts SET role=?,approved=?,first_name=?,last_name=?,email=?,phone=?,net_id=?"
            + " WHERE id=?",
        role,
        approved,
        required(body, "first_name", 100),
        required(body, "last_name", 100),
        email,
        required(body, "phone", 40),
        body.getOrDefault("net_id", Objects.toString(old.get("net_id"), "")),
        id);
    if ("true".equals(body.get("unlock")))
      db.update("UPDATE accounts SET failures=0,recovery_failures=0 WHERE id=?", id);
    boolean reset = !body.getOrDefault("password", "").isBlank();
    if (reset)
      db.update(
          "UPDATE accounts SET password_hash=? WHERE id=?",
          accounts.passwordEncoder().encode(body.get("password")),
          id);
    if (reset || !approved || !role.equals(old.get("role")))
      sessions.invalidate(old.get("username").toString());
  }

  @GetMapping("/programs")
  List<Map<String, Object>> programs(Principal p) {
    return programs.list(actor(p));
  }

  @PostMapping("/programs")
  Map<String, Object> program(Principal p, @RequestBody Map<String, Object> body) {
    return programs.save(actor(p), body);
  }

  @GetMapping("/programs/{id}/advisors")
  List<Map<String, Object>> advisors(Principal p, @PathVariable long id) {
    return programs.advisors(id, actor(p));
  }

  @PostMapping("/programs/{id}/advisors")
  void assign(Principal p, @PathVariable long id, @RequestBody Map<String, String> body) {
    programs.assign(
        id,
        Long.parseLong(required(body, "account_id", 20)),
        "true".equals(body.get("assigned")),
        actor(p));
  }
}
