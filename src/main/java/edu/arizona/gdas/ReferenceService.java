package edu.arizona.gdas;

import static edu.arizona.gdas.AdmissionsService.*;

import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReferenceService {
  private final JdbcTemplate db;
  private final AdmissionsService accounts;
  private final ApplicationService apps;
  private final FilesService files;

  private record Preview(long applicationId, Map<String, String> credentials) {}

  private final java.util.concurrent.ConcurrentHashMap<Long, Preview> outbox =
      new java.util.concurrent.ConcurrentHashMap<>();

  public ReferenceService(
      JdbcTemplate db, AdmissionsService accounts, ApplicationService apps, FilesService files) {
    this.db = db;
    this.accounts = accounts;
    this.apps = apps;
    this.files = files;
  }

  @Transactional
  public Map<String, String> invite(
      long applicationId, long referenceId, Map<String, Object> actor, Long version) {
    apps.locked(applicationId, actor, version);
    var rows =
        db.queryForList(
            "SELECT * FROM applicant_references WHERE id=? AND application_id=?",
            referenceId,
            applicationId);
    if (rows.isEmpty())
      throw bad("Save the reference in the application before requesting a letter.");
    var reference = rows.get(0);
    String email = reference.get("email").toString();
    if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
      throw bad("The reference needs a valid email address.");
    if (apps.received(referenceId)) throw bad("This reference has already submitted a letter.");
    db.update(
        "UPDATE invitations SET revoked=TRUE WHERE reference_id=? AND used=FALSE", referenceId);
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    String login = "ref-" + UUID.randomUUID();
    long invitationId =
        Database.insert(
            db,
            "INSERT INTO"
                + " invitations(application_id,email,token_hash,expires_at,login_name,reference_id)"
                + " VALUES(?,?,?,?,?,?)",
            applicationId,
            email,
            digest(code),
            java.sql.Timestamp.valueOf(LocalDateTime.now().plusDays(7)),
            login,
            referenceId);
    apps.touch(applicationId);
    apps.message(
        applicationId,
        "Recommendation invitation prepared for "
            + email
            + ". Delivery is simulated; no email was sent.");
    var credentials =
        Map.of(
            "login_name",
            login,
            "authorization_code",
            code,
            "delivery",
            "SIMULATED",
            "expires",
            "7 days",
            "recipient",
            email);
    outbox.put(invitationId, new Preview(applicationId, credentials));
    return credentials;
  }

  /** Local mail transport stand-in: credentials are only available once to authorized staff. */
  public List<Map<String, String>> preview(long applicationId, Map<String, Object> actor) {
    if (!List.of("ADMIN", "ADVISOR").contains(actor.get("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    accounts.application(applicationId, actor);
    List<Map<String, String>> messages = new ArrayList<>();
    for (var entry : outbox.entrySet()) {
      if (entry.getValue().applicationId() != applicationId) continue;
      var rows =
          db.queryForList(
              "SELECT i.*,a.decision FROM invitations i JOIN applications a ON"
                  + " a.id=i.application_id WHERE i.id=?",
              entry.getKey());
      if (outbox.remove(entry.getKey(), entry.getValue()) && !rows.isEmpty() && usable(rows.get(0)))
        messages.add(entry.getValue().credentials());
    }
    return messages;
  }

  @Transactional
  public Map<String, Object> access(Map<String, String> body, HttpSession session) {
    Integer attempts = (Integer) session.getAttribute("reference_attempts");
    if (attempts != null && attempts >= 5)
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS,
          "Too many attempts in this browser session. Use the exact invitation credentials.");
    session.removeAttribute("reference_invitation");
    String login = body.getOrDefault("login_name", "");
    String code = body.getOrDefault("authorization_code", "");
    var rows =
        login.length() > 80 || code.length() > 100
            ? List.<Map<String, Object>>of()
            : db.queryForList(
                "SELECT i.*,a.decision FROM invitations i JOIN applications a ON"
                    + " a.id=i.application_id WHERE i.login_name=? AND i.token_hash=?",
                login,
                digest(code));
    if (rows.isEmpty() || !usable(rows.get(0))) {
      session.setAttribute("reference_attempts", attempts == null ? 1 : attempts + 1);
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Invitation is invalid, expired, revoked, or already used.");
    }
    var invitation = rows.get(0);
    session.setAttribute("reference_invitation", invitation.get("id"));
    session.setAttribute("reference_attempts", 0);
    // Deliberately return no applicant records, documents, internal comments, or other letters.
    return Map.of(
        "message",
        "Invitation verified. Submit your confidential recommendation once.",
        "expires_at",
        invitation.get("expires_at"));
  }

  private boolean usable(Map<String, Object> invitation) {
    return !(Boolean) invitation.get("used")
        && !(Boolean) invitation.get("revoked")
        && ((java.sql.Timestamp) invitation.get("expires_at"))
            .toLocalDateTime()
            .isAfter(LocalDateTime.now())
        && "UNDECIDED".equals(invitation.get("decision"));
  }

  @Transactional(rollbackFor = IOException.class)
  public void submit(HttpSession session, String letter, MultipartFile file) throws IOException {
    Object id = session.getAttribute("reference_invitation");
    if (id == null)
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Verify your invitation first.");
    var lookup = db.queryForList("SELECT application_id FROM invitations WHERE id=?", id);
    if (lookup.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    long applicationId = ((Number) lookup.get(0).get("application_id")).longValue();
    // Consistent lock order with application edits and invitation issuance.
    var app = db.queryForMap("SELECT * FROM applications WHERE id=? FOR UPDATE", applicationId);
    var invitation = db.queryForMap("SELECT * FROM invitations WHERE id=? FOR UPDATE", id);
    invitation.put("decision", app.get("decision"));
    if (!usable(invitation))
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Invitation is expired, revoked, or already used.");
    if (apps.received(((Number) invitation.get("reference_id")).longValue()))
      throw bad("A recommendation is already on file for this reference.");
    String text = letter == null ? "" : letter.trim();
    boolean hasFile = file != null && !file.isEmpty();
    if (text.length() > 20000 || text.isEmpty() == !hasFile)
      throw bad(
          "Enter a letter OR upload one PDF/DOC/DOCX file, not both (text maximum 20000"
              + " characters).");
    FilesService.Upload upload = hasFile ? files.validate(file) : null;
    db.update(
        "INSERT INTO"
            + " reference_letters(invitation_id,application_id,letter_text,file_name,media_type,content)"
            + " VALUES(?,?,?,?,?,?)",
        id,
        applicationId,
        text,
        upload == null ? null : upload.name(),
        upload == null ? null : upload.mediaType(),
        upload == null ? null : upload.bytes());
    db.update("UPDATE invitations SET used=TRUE WHERE id=?", id);
    apps.touch(applicationId);
    apps.message(applicationId, "A confidential recommendation was received.");
    session.removeAttribute("reference_invitation");
  }

  public List<Map<String, Object>> letters(long applicationId, Map<String, Object> actor) {
    staff(applicationId, actor);
    return db.queryForList(
        "SELECT l.id,l.file_name,l.submitted_at,i.email FROM reference_letters l JOIN invitations i"
            + " ON i.id=l.invitation_id WHERE l.application_id=? ORDER BY l.id",
        applicationId);
  }

  public Map<String, Object> letter(long applicationId, long letterId, Map<String, Object> actor) {
    staff(applicationId, actor);
    var rows =
        db.queryForList(
            "SELECT * FROM reference_letters WHERE id=? AND application_id=?",
            letterId,
            applicationId);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return rows.get(0);
  }

  private void staff(long applicationId, Map<String, Object> actor) {
    if (!List.of("ADMIN", "ADVISOR", "REVIEWER").contains(actor.get("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    accounts.application(applicationId, actor);
  }
}
