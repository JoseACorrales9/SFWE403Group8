package edu.arizona.gdas;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdmissionsService {
  final JdbcTemplate db;
  final PasswordEncoder encoder;
  final SessionTracker sessions;

  public AdmissionsService(JdbcTemplate db, PasswordEncoder encoder, SessionTracker sessions) {
    this.db = db;
    this.encoder = encoder;
    this.sessions = sessions;
  }

  public JdbcTemplate database() {
    return db;
  }

  public PasswordEncoder passwordEncoder() {
    return encoder;
  }

  public static String required(Map<String, String> m, String k, int max) {
    String v = m.getOrDefault(k, "").trim();
    if (v.isEmpty() || v.length() > max)
      throw bad("Provide a valid " + k + " (maximum " + max + " characters).");
    return v;
  }

  static ResponseStatusException bad(String m) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, m);
  }

  static void password(String p) {
    if (p == null || p.length() < 12 || p.getBytes(StandardCharsets.UTF_8).length > 72)
      throw bad("Password must be at least 12 characters and at most 72 UTF-8 bytes.");
  }

  @Transactional
  public void register(Map<String, String> m) {
    String user = required(m, "username", 80).toLowerCase(Locale.ROOT);
    if (!user.matches("[a-z0-9._-]{3,80}"))
      throw bad("Username must contain 3–80 letters, digits, dots, underscores or hyphens.");
    password(m.get("password"));
    String email = required(m, "email", 200);
    if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) throw bad("Provide a valid email.");
    String q1 = required(m, "question1", 200), q2 = required(m, "question2", 200);
    if (q1.equalsIgnoreCase(q2)) throw bad("Choose two different security questions.");
    db.update(
        "INSERT INTO"
            + " accounts(username,password_hash,first_name,last_name,email,phone,net_id,question1,answer1,question2,answer2)"
            + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
        user,
        encoder.encode(m.get("password")),
        required(m, "first_name", 100),
        required(m, "last_name", 100),
        email,
        required(m, "phone", 40),
        m.getOrDefault("net_id", ""),
        q1,
        encoder.encode(required(m, "answer1", 72).toLowerCase(Locale.ROOT)),
        q2,
        encoder.encode(required(m, "answer2", 72).toLowerCase(Locale.ROOT)));
  }

  public Map<String, Object> account(String name) {
    var rows = db.queryForList("SELECT * FROM accounts WHERE username=?", name);
    if (rows.isEmpty()) throw new BadCredentialsException("Account unavailable");
    return rows.get(0);
  }

  // Synchronization makes the five-attempt counter atomic in this single-instance course
  // deployment.
  public synchronized Map<String, Object> authenticate(String name, String pass) {
    var u = account(name.toLowerCase(Locale.ROOT));
    if (!(Boolean) u.get("approved") || (Integer) u.get("failures") >= 5)
      throw new BadCredentialsException("Account unavailable");
    if (!encoder.matches(pass, (String) u.get("password_hash"))) {
      db.update("UPDATE accounts SET failures=failures+1 WHERE id=?", u.get("id"));
      throw new BadCredentialsException("Account unavailable");
    }
    db.update("UPDATE accounts SET failures=0 WHERE id=?", u.get("id"));
    return u;
  }

  public Map<String, Object> active(String name) {
    var u = account(name);
    if (!(Boolean) u.get("approved") || (Integer) u.get("failures") >= 5)
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return u;
  }

  public void admin(Map<String, Object> u) {
    if (!"ADMIN".equals(u.get("role"))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  }

  public Map<String, Object> publicUser(Map<String, Object> u) {
    var copy = new LinkedHashMap<>(u);
    for (String s : List.of("password_hash", "answer1", "answer2")) copy.remove(s);
    return copy;
  }

  public synchronized void recover(Map<String, String> m) {
    password(m.get("password"));
    Map<String, Object> u;
    try {
      u = account(required(m, "username", 80).toLowerCase(Locale.ROOT));
    } catch (BadCredentialsException e) {
      throw bad("Recovery failed. Contact an administrator.");
    }
    boolean ok =
        (Integer) u.get("recovery_failures") < 5
            && encoder.matches(
                m.getOrDefault("answer1", "").trim().toLowerCase(Locale.ROOT),
                (String) u.get("answer1"))
            && encoder.matches(
                m.getOrDefault("answer2", "").trim().toLowerCase(Locale.ROOT),
                (String) u.get("answer2"));
    if (!ok) {
      db.update(
          "UPDATE accounts SET recovery_failures=recovery_failures+1 WHERE id=?", u.get("id"));
      throw bad("Recovery failed. Contact an administrator.");
    }
    db.update(
        "UPDATE accounts SET password_hash=?,failures=0,recovery_failures=0 WHERE id=?",
        encoder.encode(m.get("password")),
        u.get("id"));
    sessions.invalidate((String) u.get("username"));
  }

  public Map<String, Object> application(long id, Map<String, Object> u) {
    var rows = db.queryForList("SELECT * FROM applications WHERE id=?", id);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var a = rows.get(0);
    boolean allowed =
        "ADMIN".equals(u.get("role"))
            || ("APPLICANT".equals(u.get("role")) && a.get("account_id").equals(u.get("id")))
            || ("ADVISOR".equals(u.get("role"))
                && db.queryForObject(
                        "SELECT COUNT(*) FROM program_advisors WHERE program_id=? AND account_id=?",
                        Integer.class,
                        a.get("program_id"),
                        u.get("id"))
                    > 0)
            || ("REVIEWER".equals(u.get("role"))
                && db.queryForObject(
                        "SELECT COUNT(*) FROM application_reviewers WHERE application_id=? AND"
                            + " account_id=?",
                        Integer.class,
                        id,
                        u.get("id"))
                    > 0);
    if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return a;
  }

  public static String digest(String token) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
