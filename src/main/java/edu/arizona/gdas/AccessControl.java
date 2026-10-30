package edu.arizona.gdas;

import java.util.*;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;
import static edu.arizona.gdas.AdmissionsService.*;

/**
 * Permissions use current database accounts, never the roles cached in a
 * session.
 */
@Service
public class AccessControl {
  private final JdbcTemplate db;

  public AccessControl(JdbcTemplate db) {
    this.db = db;
  }

  public void requireRole(Map<String, Object> actor, String... roles) {
    if (!Boolean.TRUE.equals(actor.get("approved")) || (Integer) actor.get("failures") >= 5
        || !Arrays.asList(roles).contains(actor.get("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  }

  private boolean assigned(String sql, Object... args) {
    return db.queryForObject(sql, Integer.class, args) > 0;
  }

  private Map<String, Object> row(String sql, long id) {
    var rows = db.queryForList(sql, id);
    if (rows.isEmpty())
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return rows.get(0);
  }

  public List<Map<String, Object>> programs(Map<String, Object> actor) {
    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR", "REVIEWER");
    return switch ((String) actor.get("role")) {
      case "ADVISOR" -> db.queryForList(
          "SELECT p.* FROM programs p JOIN program_advisors pa ON pa.program_id=p.id WHERE pa.account_id=? ORDER BY p.name",
          actor.get("id"));
      case "REVIEWER" -> db.queryForList(
          "SELECT p.* FROM programs p WHERE EXISTS (SELECT 1 FROM applications a JOIN application_reviewers ar ON ar.application_id=a.id WHERE a.program_id=p.id AND ar.account_id=?) ORDER BY p.name",
          actor.get("id"));
      default -> db.queryForList("SELECT * FROM programs ORDER BY name");
    };
  }

  public void editProgram(Map<String, Object> actor, String id) {
    requireRole(actor, "ADMIN", "ADVISOR");
    if (id == null || id.isBlank()) {
      requireRole(actor, "ADMIN");
      return;
    }
    long programId = Long.parseLong(id);
    row("SELECT id FROM programs WHERE id=?", programId);
    if ("ADVISOR".equals(actor.get("role"))
        && !assigned("SELECT COUNT(*) FROM program_advisors WHERE program_id=? AND account_id=?", programId,
            actor.get("id")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  }

  public List<Map<String, Object>> applications(Map<String, Object> actor) {
    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR", "REVIEWER");
    return switch ((String) actor.get("role")) {
      case "ADMIN" -> db.queryForList("SELECT * FROM applications ORDER BY id");
      case "STUDENT", "APPLICANT" ->
        db.queryForList("SELECT * FROM applications WHERE account_id=? ORDER BY id", actor.get("id"));
      case "ADVISOR" -> db.queryForList(
          "SELECT a.* FROM applications a JOIN program_advisors pa ON pa.program_id=a.program_id WHERE pa.account_id=? ORDER BY a.id",
          actor.get("id"));
      default -> db.queryForList(
          "SELECT a.* FROM applications a JOIN application_reviewers ar ON ar.application_id=a.id WHERE ar.account_id=? ORDER BY a.id",
          actor.get("id"));
    };
  }

  public Map<String, Object> application(long id, Map<String, Object> actor) {
    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR", "REVIEWER");
    var application = row("SELECT * FROM applications WHERE id=?", id);
    boolean allowed = switch ((String) actor.get("role")) {
      case "ADMIN" -> true;
      case "STUDENT", "APPLICANT" -> actor.get("id").equals(application.get("account_id"));
      case "ADVISOR" -> assigned("SELECT COUNT(*) FROM program_advisors WHERE program_id=? AND account_id=?",
          application.get("program_id"), actor.get("id"));
      default -> assigned("SELECT COUNT(*) FROM application_reviewers WHERE application_id=? AND account_id=?", id,
          actor.get("id"));
    };
    if (!allowed)
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return application;
  }

  public Map<String, Object> editApplication(long id, Map<String, Object> actor) {
    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT");
    var application = application(id, actor);
    return row("SELECT * FROM applications WHERE id=? FOR UPDATE", id);
  }

  public Map<String, Object> assignments(Map<String, Object> actor) {
    requireRole(actor, "ADMIN");
    return Map.of("advisors",
        db.queryForList("SELECT program_id,account_id FROM program_advisors ORDER BY program_id,account_id"),
        "reviewers", db.queryForList(
            "SELECT application_id,account_id FROM application_reviewers ORDER BY application_id,account_id"));
  }

  @Transactional
  public void assign(Map<String, Object> actor, Map<String, String> input) {
    requireRole(actor, "ADMIN");
    String type = required(input, "type", 20), enabled = required(input, "assigned", 5);
    if (!List.of("ADVISOR", "REVIEWER").contains(type) || !List.of("true", "false").contains(enabled))
      throw bad("Invalid assignment type or assigned flag.");
    long accountId = Long.parseLong(required(input, "account_id", 20)),
        resourceId = Long.parseLong(required(input, "resource_id", 20));
    var target = row("SELECT * FROM accounts WHERE id=? FOR UPDATE", accountId);
    boolean advisor = "ADVISOR".equals(type);
    row(advisor ? "SELECT id FROM programs WHERE id=?" : "SELECT id FROM applications WHERE id=?", resourceId);
    if ("true".equals(enabled) && (!type.equals(target.get("role")) || !Boolean.TRUE.equals(target.get("approved"))))
      throw bad("Assign an approved account with the matching role.");
    // Identifiers are selected only from fixed server-side strings.
    String table = advisor ? "program_advisors" : "application_reviewers",
        column = advisor ? "program_id" : "application_id";
    db.update("DELETE FROM " + table + " WHERE " + column + "=? AND account_id=?", resourceId, accountId);
    if ("true".equals(enabled))
      db.update("INSERT INTO " + table + "(" + column + ",account_id) VALUES(?,?)", resourceId, accountId);
  }

  public List<Map<String, Object>> supportAccounts(Map<String, Object> actor) {
    requireRole(actor, "ADMIN", "IT");
    return db.queryForList("SELECT id,username,failures,recovery_failures FROM accounts ORDER BY username");
  }

  @Transactional
  public void unlock(Map<String, Object> actor, long id) {
    requireRole(actor, "ADMIN", "IT");
    if (db.update("UPDATE accounts SET failures=0,recovery_failures=0 WHERE id=?", id) == 0)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  @Transactional
  public void submitLetter(Map<String, Object> actor, Map<String, String> input) {
    requireRole(actor, "REFERENCE");
    String body = required(input, "body", 4000);
    List<Map<String, Object>> invitations;
    if (actor.containsKey("invitation_id")) {
      if (!Set.of("body").containsAll(input.keySet()))
        throw bad("This login can submit only its invited letter.");
      invitations = db.queryForList(
          "SELECT * FROM invitations WHERE id=? AND token_hash=? AND used=FALSE AND expires_at>CURRENT_TIMESTAMP FOR UPDATE",
          actor.get("invitation_id"), actor.get("invitation_version"));
    } else {
      String token = required(input, "token", 100);
      invitations = db.queryForList(
          "SELECT i.* FROM invitations i WHERE i.token_hash=? AND LOWER(i.email)=LOWER(?) AND i.used=FALSE AND i.expires_at>CURRENT_TIMESTAMP AND NOT EXISTS (SELECT 1 FROM recommendation_invitation_details d WHERE d.invitation_id=i.id) FOR UPDATE",
          digest(token), actor.get("email"));
    }
    if (invitations.isEmpty())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invitation is unavailable.");
    var invitation = invitations.get(0);
    int consumed = db.update(
        "UPDATE invitations SET used=TRUE WHERE id=? AND used=FALSE AND expires_at>CURRENT_TIMESTAMP",
        invitation.get("id"));
    if (consumed != 1)
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invitation is unavailable.");
    db.update("INSERT INTO recommendation_letters(invitation_id,reference_id,body) VALUES(?,?,?)", invitation.get("id"),
        actor.get("id"), body);
  }

  @Transactional
  public void submitLetterUpload(Map<String, Object> actor, MultipartFile file) {
    requireRole(actor, "REFERENCE");
    if (!actor.containsKey("invitation_id"))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "File uploads require a current system-issued recommendation invitation.");
    if (file == null || file.isEmpty())
      throw bad("Choose a recommendation letter file.");
    if (file.getSize() > 10L * 1024 * 1024)
      throw bad("Recommendation letters must be 10 MB or smaller.");

    String original = Objects.toString(file.getOriginalFilename(), "recommendation-letter");
    original = original.replace('\\', '/');
    int slash = original.lastIndexOf('/');
    if (slash >= 0) {
      original = original.substring(slash + 1);
    }
    if (slash >= 0)
      original = original.substring(slash + 1);
    String filename = original.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
    if (filename.isBlank())
      filename = "recommendation-letter";
    if (filename.length() > 200)
      filename = filename.substring(0, 200);
    String lower = filename.toLowerCase(Locale.ROOT);
    String contentType;
    if (lower.endsWith(".pdf"))
      contentType = "application/pdf";
    else if (lower.endsWith(".doc"))
      contentType = "application/msword";
    else if (lower.endsWith(".docx"))
      contentType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    else
      throw bad("Upload a PDF, DOC, or DOCX recommendation letter.");

    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      throw bad("The recommendation letter could not be read.");
    }
    boolean validSignature = contentType.equals("application/pdf")
        ? bytes.length >= 5 && new String(bytes, 0, 5, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-")
        : contentType.equals("application/msword")
            ? bytes.length >= 8 && (bytes[0] & 255) == 0xD0 && (bytes[1] & 255) == 0xCF && (bytes[2] & 255) == 0x11
                && (bytes[3] & 255) == 0xE0
            : bytes.length >= 4 && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 3 && bytes[3] == 4;
    if (!validSignature)
      throw bad("The selected file does not match its PDF or Word file extension.");
    String suppliedType = file.getContentType();
    if (suppliedType != null && !suppliedType.isBlank() && !suppliedType.equals("application/octet-stream")
        && !suppliedType.equals(contentType))
      throw bad("The uploaded file type does not match its extension.");

    List<Map<String, Object>> invitations = db.queryForList(
        "SELECT * FROM invitations WHERE id=? AND token_hash=? AND used=FALSE AND expires_at>CURRENT_TIMESTAMP FOR UPDATE",
        actor.get("invitation_id"), actor.get("invitation_version"));
    if (invitations.isEmpty())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invitation is unavailable.");
    var invitation = invitations.get(0);
    int consumed = db.update(
        "UPDATE invitations SET used=TRUE WHERE id=? AND used=FALSE AND expires_at>CURRENT_TIMESTAMP",
        invitation.get("id"));
    if (consumed != 1)
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invitation is unavailable.");
    db.update("INSERT INTO recommendation_letters(invitation_id,reference_id,body) VALUES(?,?,?)",
        invitation.get("id"), actor.get("id"), "Uploaded recommendation letter: " + filename);
    long letterId = db.queryForObject("SELECT id FROM recommendation_letters WHERE invitation_id=?", Long.class,
        invitation.get("id"));
    db.update(
        "INSERT INTO recommendation_letter_attachments(recommendation_letter_id,file_name,content_type,file_size,file_data) VALUES(?,?,?,?,?)",
        letterId, filename, contentType, bytes.length, bytes);
  }

  public List<Map<String, Object>> letters(Map<String, Object> actor, long applicationId) {
    requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER");
    application(applicationId, actor);
    return db.queryForList("SELECT l.id,l.reference_id,l.body,l.created_at,f.file_name,f.content_type,f.file_size "
        + "FROM recommendation_letters l JOIN invitations i ON i.id=l.invitation_id "
        + "LEFT JOIN recommendation_letter_attachments f ON f.recommendation_letter_id=l.id "
        + "WHERE i.application_id=? ORDER BY l.id", applicationId);
  }

  public Map<String, Object> letterFile(Map<String, Object> actor, long applicationId, long letterId) {
    requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER");
    application(applicationId, actor);
    List<Map<String, Object>> files = db.query(
        "SELECT f.file_name,f.content_type,f.file_data FROM recommendation_letter_attachments f "
            + "JOIN recommendation_letters l ON l.id=f.recommendation_letter_id JOIN invitations i ON i.id=l.invitation_id "
            + "WHERE i.application_id=? AND l.id=?",
        (rs, rowNum) -> {
          Map<String, Object> result = new LinkedHashMap<>();
          result.put("file_name", rs.getString("file_name"));
          result.put("content_type", rs.getString("content_type"));
          result.put("file_data", rs.getBytes("file_data"));
          return result;
        }, applicationId, letterId);
    if (files.isEmpty())
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return files.get(0);
  }
}
