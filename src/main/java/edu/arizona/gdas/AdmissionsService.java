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
  final JdbcTemplate db;
  final PasswordEncoder encoder;
  final AccessControl access;

  public AdmissionsService(JdbcTemplate db, PasswordEncoder encoder, AccessControl access) {
    this.db = db;
    this.encoder = encoder;
    this.access = access;
  }

  public JdbcTemplate database() {
    return db;
  }

  public PasswordEncoder passwordEncoder() {
    return encoder;
  }

  public static String required(Map<String, String> m, String k, int max) {
    String v = Objects.toString(m.get(k), "").trim();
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
    if (!EmailAddressValidator.isValid(email))
      throw bad("Provide a valid email.");
    String q1 = required(m, "question1", 200), q2 = required(m, "question2", 200);
    if (q1.equalsIgnoreCase(q2))
      throw bad("Choose two different security questions.");
    db.update(
        "INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,net_id,question1,answer1,question2,answer2,role) VALUES(?,?,?,?,?,?,?,?,?,?,?,'STUDENT')",
        user, encoder.encode(m.get("password")), required(m, "first_name", 100), required(m, "last_name", 100), email,
        required(m, "phone", 40), m.getOrDefault("net_id", ""), q1,
        encoder.encode(required(m, "answer1", 72).toLowerCase(Locale.ROOT)), q2,
        encoder.encode(required(m, "answer2", 72).toLowerCase(Locale.ROOT)));
  }

  public Map<String, Object> account(String name) {
    var rows = db.queryForList("SELECT * FROM accounts WHERE username=?", name);
    if (rows.isEmpty())
      throw new BadCredentialsException("Account unavailable");
    return rows.get(0);
  }

  // Synchronization makes the five-attempt counter atomic in this single-instance
  // course deployment.
  public synchronized Map<String, Object> authenticate(String name, String pass) {
    var u = account(name.toLowerCase(Locale.ROOT));
    if (!(Boolean) u.get("approved") || (Integer) u.get("failures") >= 5)
      throw new BadCredentialsException("Account unavailable");
    attachInvitationScope(u, true);
    if (!encoder.matches(pass, (String) u.get("password_hash"))) {
      db.update("UPDATE accounts SET failures=failures+1 WHERE id=?", u.get("id"));
      throw new BadCredentialsException("Account unavailable");
    }
    if (u.containsKey("invitation_version") && !MessageDigest.isEqual(digest(pass).getBytes(StandardCharsets.UTF_8),
        u.get("invitation_version").toString().getBytes(StandardCharsets.UTF_8)))
      throw new BadCredentialsException("Account unavailable");
    db.update("UPDATE accounts SET failures=0 WHERE id=?", u.get("id"));
    return u;
  }

  public Map<String, Object> active(String name) {
    var u = account(name);
    if (!(Boolean) u.get("approved") || (Integer) u.get("failures") >= 5)
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    attachInvitationScope(u, false);
    return u;
  }

  public void admin(Map<String, Object> u) {
    if (!"ADMIN".equals(u.get("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  }

  public Map<String, Object> publicUser(Map<String, Object> u) {
    var copy = new LinkedHashMap<String, Object>();

    for (var entry : u.entrySet()) {
      String key = entry.getKey().toLowerCase(java.util.Locale.ROOT);

      if (!Set.of("password_hash", "answer1", "answer2", "invitation_version").contains(key)) {
        copy.put(key, entry.getValue());
      }
    }

    copy.put("invitation_account", isInvitationAccount(u));
    copy.put("approval_status", approvalStatus(u));

    return copy;
  }

  private String approvalStatus(Map<String, Object> u) {
    if (Boolean.TRUE.equals(u.get("approved")))
      return "APPROVED";
    var decisions = db.queryForList("SELECT decision FROM account_reviews WHERE account_id=? ORDER BY id DESC LIMIT 1",
        String.class, u.get("id"));
    return !decisions.isEmpty() && "REJECT".equals(decisions.get(0)) ? "REJECTED" : "PENDING";
  }

  private boolean isInvitationAccount(Map<String, Object> u) {
    return db.queryForObject("SELECT COUNT(*) FROM recommendation_invitation_details WHERE reference_account_id=?",
        Integer.class, u.get("id")) > 0;
  }

  private void attachInvitationScope(Map<String, Object> u, boolean login) {
    var rows = db.queryForList(
        "SELECT i.id,i.token_hash,i.used,i.expires_at FROM invitations i JOIN recommendation_invitation_details d ON d.invitation_id=i.id WHERE d.reference_account_id=?",
        u.get("id"));
    if (rows.isEmpty())
      return;
    var invitation = rows.get(0);
    boolean valid = "REFERENCE".equals(u.get("role")) && !Boolean.TRUE.equals(invitation.get("used"))
        && ((java.sql.Timestamp) invitation.get("expires_at")).toInstant().isAfter(Instant.now());
    if (!login) {
      var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext()
          .getAuthentication();
      valid = valid && authentication != null && authentication.getPrincipal() instanceof InvitationPrincipal principal
          && principal.username().equals(u.get("username")) && principal.version().equals(invitation.get("token_hash"));
    }
    if (!valid) {
      if (login)
        throw new BadCredentialsException("Account unavailable");
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "Invitation expired, replaced or already submitted. Sign in with the latest invitation.");
    }
    u.put("invitation_id", invitation.get("id"));
    u.put("invitation_version", invitation.get("token_hash"));
  }

  private Map<String, Object> accountForReview(long id) {
    var rows = db.queryForList("SELECT * FROM accounts WHERE id=? FOR UPDATE", id);
    if (rows.isEmpty())
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return rows.get(0);
  }

  // Both entry points lock the account and commit its access flag and audit
  // record together.
  @Transactional
  public void reviewAccount(String administrator, long id, String decision) {
    var actor = active(administrator);
    access.requireRole(actor, "ADMIN", "IT");
    if (!List.of("APPROVE", "REJECT").contains(decision == null ? "" : decision))
      throw bad("Choose APPROVE or REJECT.");
    recordReview(actor, accountForReview(id), decision);
  }

  @Transactional
  public void updateApproval(String administrator, long id, boolean approved) {
    var actor = active(administrator);
    access.requireRole(actor, "ADMIN", "IT");
    var target = accountForReview(id);
    if (approved != (Boolean) target.get("approved"))
      recordReview(actor, target, approved ? "APPROVE" : "REJECT");
  }

  private void recordReview(Map<String, Object> actor, Map<String, Object> target, String decision) {
    if ("IT".equals(actor.get("role")) && List.of("ADMIN", "IT").contains(target.get("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only administrators manage privileged accounts.");
    boolean approved = "APPROVE".equals(decision);
    if (actor.get("id").equals(target.get("id")) && !approved)
      throw bad("You cannot disable your own administrator account.");
    String status = approvalStatus(target);
    if ((approved && "APPROVED".equals(status)) || (!approved && "REJECTED".equals(status)))
      return;
    db.update("UPDATE accounts SET approved=? WHERE id=?", approved, target.get("id"));
    db.update("INSERT INTO account_reviews(account_id,administrator_id,decision) VALUES(?,?,?)", target.get("id"),
        actor.get("id"), decision);
  }

  public List<Map<String, Object>> accountReviews(String administrator, long id) {
    access.requireRole(active(administrator), "ADMIN", "IT");
    if (db.queryForObject("SELECT COUNT(*) FROM accounts WHERE id=?", Integer.class, id) == 0)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return db.queryForList(
        "SELECT r.id,r.account_id,r.administrator_id,a.username AS administrator,r.decision,r.created_at FROM account_reviews r JOIN accounts a ON a.id=r.administrator_id WHERE r.account_id=? ORDER BY r.id DESC",
        id);
  }

  public synchronized void recover(Map<String, String> m) {
    password(m.get("password"));
    Map<String, Object> u;
    try {
      u = account(required(m, "username", 80).toLowerCase(Locale.ROOT));
    } catch (BadCredentialsException e) {
      throw bad("Recovery failed. Contact an administrator.");
    }
    if (isInvitationAccount(u))
      throw bad("Contact the inviting advisor for a new authorization code.");
    boolean ok = (Integer) u.get("recovery_failures") < 5
        && encoder.matches(m.getOrDefault("answer1", "").trim().toLowerCase(Locale.ROOT), (String) u.get("answer1"))
        && encoder.matches(m.getOrDefault("answer2", "").trim().toLowerCase(Locale.ROOT), (String) u.get("answer2"));
    if (!ok) {
      db.update("UPDATE accounts SET recovery_failures=recovery_failures+1 WHERE id=?", u.get("id"));
      throw bad("Recovery failed. Contact an administrator.");
    }
    db.update("UPDATE accounts SET password_hash=?,failures=0,recovery_failures=0 WHERE id=?",
        encoder.encode(m.get("password")), u.get("id"));
  }

  public Map<String, Object> application(long id, Map<String, Object> u) {
    return access.application(id, u);
  }

  public static String digest(String token) {
    try {
      return HexFormat.of()
          .formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
