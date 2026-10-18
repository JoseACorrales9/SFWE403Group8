package edu.arizona.gdas;

import static edu.arizona.gdas.AdmissionsService.*;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class ApplicationController {
  private final AdmissionsService accounts;
  private final ApplicationService apps;
  private final ReferenceService references;
  private final JdbcTemplate db;

  public ApplicationController(
      AdmissionsService accounts,
      ApplicationService apps,
      ReferenceService references,
      JdbcTemplate db) {
    this.accounts = accounts;
    this.apps = apps;
    this.references = references;
    this.db = db;
  }

  private Map<String, Object> actor(Principal p) {
    return accounts.active(p.getName());
  }

  @GetMapping("/applications")
  List<Map<String, Object>> list(Principal p) {
    return apps.list(actor(p));
  }

  @PostMapping("/applications")
  Map<String, Object> create(Principal p, @RequestBody Map<String, String> body) {
    return apps.create(actor(p), body);
  }

  @GetMapping("/applications/{id}")
  Map<String, Object> get(Principal p, @PathVariable long id) {
    return apps.get(id, actor(p));
  }

  @PostMapping("/applications/{id}")
  Map<String, Object> save(
      Principal p, @PathVariable long id, @RequestBody Map<String, Object> body) {
    return apps.save(id, actor(p), body);
  }

  @PostMapping("/applications/{id}/submit")
  Map<String, Object> submit(
      Principal p, @PathVariable long id, @RequestBody Map<String, Object> body) {
    return apps.submit(id, actor(p), ApplicationService.version(body));
  }

  @PostMapping("/applications/{id}/payment")
  Map<String, Object> payment(
      Principal p, @PathVariable long id, @RequestBody Map<String, Object> body) {
    if (!Boolean.TRUE.equals(body.get("confirm_simulation")))
      throw bad("Confirm that payment is a simulation with no actual charge.");
    return apps.payment(id, actor(p), ApplicationService.version(body));
  }

  @PostMapping("/applications/{id}/documents")
  Map<String, Object> upload(
      Principal p,
      @PathVariable long id,
      @RequestParam Long version,
      @RequestParam String category,
      @RequestParam(required = false) Long education_id,
      @RequestParam MultipartFile file)
      throws IOException {
    return apps.upload(id, actor(p), version, category, education_id, file);
  }

  @GetMapping("/applications/{id}/documents/{documentId}")
  ResponseEntity<byte[]> download(Principal p, @PathVariable long id, @PathVariable long documentId)
      throws Exception {
    return download(apps.download(id, documentId, actor(p)));
  }

  @DeleteMapping("/applications/{id}/documents/{documentId}")
  Map<String, Object> delete(
      Principal p,
      @PathVariable long id,
      @PathVariable long documentId,
      @RequestBody Map<String, Object> body) {
    return apps.deleteDocument(id, documentId, actor(p), ApplicationService.version(body));
  }

  @GetMapping("/applications/{id}/messages")
  List<Map<String, Object>> messages(Principal p, @PathVariable long id) {
    accounts.application(id, actor(p));
    return db.queryForList("SELECT * FROM messages WHERE application_id=? ORDER BY id", id);
  }

  @PostMapping("/applications/{id}/messages")
  @Transactional
  void message(Principal p, @PathVariable long id, @RequestBody Map<String, String> body) {
    var actor = actor(p);
    accounts.application(id, actor);
    if (!List.of("ADMIN", "ADVISOR").contains(actor.get("role")))
      throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN);
    apps.message(id, required(body, "body", 2000));
  }

  @PostMapping("/applications/{id}/invitations")
  Map<String, String> invite(
      Principal p, @PathVariable long id, @RequestBody Map<String, Object> body) {
    references.invite(
        id,
        Long.parseLong(Objects.toString(body.get("reference_id"), "")),
        actor(p),
        ApplicationService.version(body));
    return Map.of(
        "delivery",
        "SIMULATED",
        "message",
        "Invitation requested. An administrator or assigned advisor can open the one-time simulated"
            + " email preview.");
  }

  @PostMapping("/applications/{id}/invitation-preview")
  List<Map<String, String>> preview(Principal p, @PathVariable long id) {
    return references.preview(id, actor(p));
  }

  @PostMapping("/reference/access")
  Map<String, Object> access(@RequestBody Map<String, String> body, HttpServletRequest request) {
    var result = references.access(body, request.getSession());
    request.changeSessionId();
    return result;
  }

  @PostMapping("/reference/letter")
  void letter(
      HttpServletRequest request,
      @RequestParam(required = false) String letter_text,
      @RequestParam(required = false) MultipartFile file)
      throws IOException {
    references.submit(request.getSession(), letter_text, file);
  }

  @GetMapping("/applications/{id}/letters")
  List<Map<String, Object>> letters(Principal p, @PathVariable long id) {
    return references.letters(id, actor(p));
  }

  @GetMapping("/applications/{id}/letters/{letterId}")
  ResponseEntity<byte[]> letter(Principal p, @PathVariable long id, @PathVariable long letterId)
      throws Exception {
    var record = references.letter(id, letterId, actor(p));
    if (record.get("file_name") == null)
      return ResponseEntity.ok()
          .contentType(MediaType.TEXT_PLAIN)
          .header(
              HttpHeaders.CONTENT_DISPOSITION,
              ContentDisposition.attachment()
                  .filename("recommendation-" + letterId + ".txt")
                  .build()
                  .toString())
          .body(record.get("letter_text").toString().getBytes(StandardCharsets.UTF_8));
    return download(record);
  }

  private ResponseEntity<byte[]> download(Map<String, Object> record) throws Exception {
    Object content = record.get("content");
    byte[] bytes;
    if (content instanceof byte[] data) bytes = data;
    else {
      var blob = (java.sql.Blob) content;
      bytes = blob.getBytes(1, (int) blob.length());
    }
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(record.get("media_type").toString()))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(record.get("file_name").toString(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("X-Content-Type-Options", "nosniff")
        .body(bytes);
  }
}
