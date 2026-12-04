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
  private static final String INVITATION_ID = "invitation_id";
  private static final long MAX_RECOMMENDATION_BYTES = 10L * 1024 * 1024;
  private static final String PDF_TYPE = "application/pdf";
  private static final String DOC_TYPE = "application/msword";
  private static final String DOCX_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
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
    if (actor.containsKey(INVITATION_ID))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);

    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR", "REVIEWER", "IT", "REFERENCE");

    var rows = db.queryForList("SELECT * FROM programs ORDER BY name");

    var editable = "ADVISOR".equals(actor.get("role"))
        ? db.queryForList(
            "SELECT program_id FROM program_advisors WHERE account_id=?",
            Long.class,
            actor.get("id"))
        : List.<Long>of();

    var result = new ArrayList<Map<String, Object>>();

    for (var row : rows) {
      Map<String, Object> program = new LinkedHashMap<>();

      for (var entry : row.entrySet()) {
        program.put(entry.getKey().toLowerCase(java.util.Locale.ROOT), entry.getValue());
      }

      long programId = ((Number) program.get("id")).longValue();

      program.put("can_edit",
          "ADMIN".equals(actor.get("role")) || editable.contains(programId));

      result.add(program);
    }

    return result;
  }

  public void editProgram(Map<String, Object> actor, String id) {
    requireRole(actor, "ADMIN", "ADVISOR");
    if (id == null || id.isBlank()) {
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

  // Static role predicates are shared by batched report child/context queries.
  String scope(Map<String, Object> actor) {
    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR", "REVIEWER");
    return switch (actor.get("role").toString()) {
      case "ADMIN" -> "1=1";
      case "STUDENT", "APPLICANT" -> "a.account_id=?";
      case "ADVISOR" ->
        "EXISTS(SELECT 1 FROM program_advisors pa WHERE pa.program_id=a.program_id AND pa.account_id=?)";
      default -> "EXISTS(SELECT 1 FROM application_reviewers ar WHERE ar.application_id=a.id AND ar.account_id=?)";
    };
  }

  Object[] scopeArgs(Map<String, Object> actor) {
    return "ADMIN".equals(actor.get("role")) ? new Object[0] : new Object[] { actor.get("id") };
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
    requireRole(actor, "ADMIN", "STUDENT", "APPLICANT", "ADVISOR");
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
    long accountId = Long.parseLong(required(input, "account_id", 20));
    long resourceId = Long.parseLong(required(input, "resource_id", 20));
    var target = row("SELECT * FROM accounts WHERE id=? FOR UPDATE", accountId);
    boolean advisor = "ADVISOR".equals(type);
    if (advisor) {
      row("SELECT id FROM programs WHERE id=?", resourceId);
    } else {
      row("SELECT id FROM applications WHERE id=?", resourceId);
    }
    if ("true".equals(enabled) && (!type.equals(target.get("role")) || !Boolean.TRUE.equals(target.get("approved"))))
      throw bad("Assign an approved account with the matching role.");
    if (advisor) {
      db.update("DELETE FROM program_advisors WHERE program_id=? AND account_id=?", resourceId, accountId);
      if ("true".equals(enabled)) {
        db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)", resourceId, accountId);
      }
    } else {
      db.update("DELETE FROM application_reviewers WHERE application_id=? AND account_id=?", resourceId, accountId);
      if ("true".equals(enabled)) {
        db.update("INSERT INTO application_reviewers(application_id,account_id) VALUES(?,?)", resourceId, accountId);
      }
    }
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
    if (actor.containsKey(INVITATION_ID)) {
      if (!Set.of("body").containsAll(input.keySet()))
        throw bad("This login can submit only its invited letter.");
      invitations = db.queryForList(
          "SELECT * FROM invitations WHERE id=? AND token_hash=? AND used=FALSE AND expires_at>CURRENT_TIMESTAMP FOR UPDATE",
          actor.get(INVITATION_ID), actor.get("invitation_version"));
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
    if (!actor.containsKey(INVITATION_ID))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "File uploads require a current system-issued recommendation invitation.");
    if (file == null || file.isEmpty())
      throw bad("Choose a recommendation letter file.");
    if (file.getSize() > MAX_RECOMMENDATION_BYTES)
      throw bad("Recommendation letters must be 10 MB or smaller.");

    String filename = safeFilename(file.getOriginalFilename());
    String contentType = uploadedContentType(filename);
    byte[] bytes = fileBytes(file);
    if (!hasValidSignature(contentType, bytes))
      throw bad("The selected file does not match its PDF or Word file extension.");
    if (!contentTypeMatches(file.getContentType(), contentType))
      throw bad("The uploaded file type does not match its extension.");

    List<Map<String, Object>> invitations = db.queryForList(
        "SELECT * FROM invitations WHERE id=? AND token_hash=? AND used=FALSE AND expires_at>CURRENT_TIMESTAMP FOR UPDATE",
        actor.get(INVITATION_ID), actor.get("invitation_version"));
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

  private static String safeFilename(String suppliedName) {
    String normalized = Objects.toString(suppliedName, "recommendation-letter").replace('\\', '/');
    int slash = normalized.lastIndexOf('/');
    String basename = slash < 0 ? normalized : normalized.substring(slash + 1);
    String filename = basename.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
    if (filename.isBlank()) {
      filename = "recommendation-letter";
    }
    return filename.length() > 200 ? filename.substring(0, 200) : filename;
  }

  private static String uploadedContentType(String filename) {
    String lower = filename.toLowerCase(Locale.ROOT);
    if (lower.endsWith(".pdf")) {
      return PDF_TYPE;
    }
    if (lower.endsWith(".doc")) {
      return DOC_TYPE;
    }
    if (lower.endsWith(".docx")) {
      return DOCX_TYPE;
    }
    throw bad("Upload a PDF, DOC, or DOCX recommendation letter.");
  }

  private static boolean contentTypeMatches(String suppliedType, String expectedType) {
    return suppliedType == null || suppliedType.isBlank() || suppliedType.equals("application/octet-stream")
        || suppliedType.equals(expectedType);
  }

  private static byte[] fileBytes(MultipartFile file) {
    try {
      return file.getBytes();
    } catch (IOException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The recommendation letter could not be read.", e);
    }
  }

  private static boolean hasValidSignature(String contentType, byte[] bytes) {
    if (PDF_TYPE.equals(contentType)) {
      return bytes.length >= 5
          && new String(bytes, 0, 5, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-");
    }
    if (DOC_TYPE.equals(contentType)) {
      return bytes.length >= 8 && (bytes[0] & 255) == 0xD0 && (bytes[1] & 255) == 0xCF
          && (bytes[2] & 255) == 0x11 && (bytes[3] & 255) == 0xE0;
    }
    return bytes.length >= 4 && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 3 && bytes[3] == 4;
  }

  public List<Map<String, Object>> letters(Map<String, Object> actor, long applicationId) {
    requireRole(actor, "ADMIN", "ADVISOR", "REVIEWER");
    application(applicationId, actor);
    return db.queryForList("SELECT l.id,l.reference_id,l.body,l.created_at,f.file_name,f.content_type,f.file_size,"
        + "d.recommender_name,i.email AS recommender_email,a.first_name AS applicant_first_name,"
        + "a.last_name AS applicant_last_name,p.name AS program_name "
        + "FROM recommendation_letters l JOIN invitations i ON i.id=l.invitation_id "
        + "JOIN applications x ON x.id=i.application_id JOIN programs p ON p.id=x.program_id "
        + "JOIN accounts a ON a.id=x.account_id "
        + "LEFT JOIN recommendation_invitation_details d ON d.invitation_id=i.id "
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
