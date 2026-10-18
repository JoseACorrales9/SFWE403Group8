package edu.arizona.gdas;

import static edu.arizona.gdas.AdmissionsService.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ApplicationService {
  private final JdbcTemplate db;
  private final AdmissionsService accounts;
  private final ProgramService programs;
  private final FilesService files;
  private final ObjectMapper json;
  private static final Set<String> FIELDS =
      Set.of(
          "full_name",
          "pronoun",
          "mailing_address",
          "email",
          "phone",
          "date_of_birth",
          "citizenship",
          "country_of_birth",
          "residence",
          "visa",
          "military",
          "prior_ua",
          "tuition",
          "ethnicity",
          "international",
          "statement",
          "sponsor",
          "sponsor_details",
          "ta_ra",
          "ta_ra_details",
          "funding",
          "scholarship_sufficient",
          "english_test_date",
          "english_score",
          "supplemental_answers",
          "legacy_notes");

  public ApplicationService(
      JdbcTemplate db,
      AdmissionsService accounts,
      ProgramService programs,
      FilesService files,
      ObjectMapper json) {
    this.db = db;
    this.accounts = accounts;
    this.programs = programs;
    this.files = files;
    this.json = json;
  }

  Map<String, Object> details(Map<String, Object> app) {
    try {
      return json.readValue(
          app.get("details").toString(), new TypeReference<LinkedHashMap<String, Object>>() {});
    } catch (Exception e) {
      throw new IllegalStateException("Cannot read application details", e);
    }
  }

  public boolean canEdit(Map<String, Object> actor) {
    return List.of("ADMIN", "ADVISOR", "APPLICANT").contains(actor.get("role"));
  }

  Map<String, Object> locked(long id, Map<String, Object> actor, Long expected) {
    accounts.application(id, actor);
    var app = db.queryForMap("SELECT * FROM applications WHERE id=? FOR UPDATE", id);
    if (!canEdit(actor)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    if (!"UNDECIDED".equals(app.get("decision")))
      throw bad("A final decision prevents further changes.");
    if (expected == null) throw bad("Application version is required. Reload the application.");
    if (((Number) app.get("version")).longValue() != expected)
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "This application changed. Reload it before saving; keep a copy of any unsaved edits.");
    return app;
  }

  void touch(long id) {
    db.update(
        "UPDATE applications SET version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?", id);
  }

  void message(long id, String text) {
    db.update("INSERT INTO messages(application_id,body) VALUES(?,?)", id, text);
  }

  public List<Map<String, Object>> list(Map<String, Object> actor) {
    String role = actor.get("role").toString();
    List<Map<String, Object>> rows;
    if (role.equals("ADMIN")) rows = db.queryForList("SELECT * FROM applications ORDER BY id");
    else if (role.equals("APPLICANT"))
      rows =
          db.queryForList(
              "SELECT * FROM applications WHERE account_id=? ORDER BY id", actor.get("id"));
    else if (role.equals("ADVISOR"))
      rows =
          db.queryForList(
              "SELECT a.* FROM applications a JOIN program_advisors p ON p.program_id=a.program_id"
                  + " WHERE p.account_id=? ORDER BY a.id",
              actor.get("id"));
    else if (role.equals("REVIEWER"))
      rows =
          db.queryForList(
              "SELECT a.* FROM applications a JOIN application_reviewers r ON r.application_id=a.id"
                  + " WHERE r.account_id=? ORDER BY a.id",
              actor.get("id"));
    else throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return rows.stream()
        .map(
            a -> {
              var row = new LinkedHashMap<>(a);
              row.remove("program_snapshot");
              row.remove("details");
              row.put("program_name", programs.snapshotData(a).get("name"));
              row.put("can_edit", canEdit(actor) && "UNDECIDED".equals(a.get("decision")));
              return (Map<String, Object>) row;
            })
        .toList();
  }

  public Map<String, Object> get(long id, Map<String, Object> actor) {
    var app = new LinkedHashMap<>(accounts.application(id, actor));
    app.put("details", details(app));
    app.put(
        "education",
        db.queryForList("SELECT * FROM education WHERE application_id=? ORDER BY position,id", id));
    app.put(
        "references",
        db.queryForList(
            "SELECT r.*,EXISTS(SELECT 1 FROM reference_letters l JOIN invitations i ON"
                + " i.id=l.invitation_id WHERE i.reference_id=r.id) AS received FROM"
                + " applicant_references r WHERE r.application_id=? ORDER BY position,id",
            id));
    app.put(
        "documents",
        db.queryForList(
            "SELECT id,education_id,category,file_name,media_type,size_bytes,uploaded_at FROM"
                + " documents WHERE application_id=? ORDER BY id",
            id));
    app.put("program", programs.snapshotData(app));
    app.remove("program_snapshot");
    app.put("can_edit", canEdit(actor) && "UNDECIDED".equals(app.get("decision")));
    app.put(
        "can_view_letters", List.of("ADMIN", "ADVISOR", "REVIEWER").contains(actor.get("role")));
    app.put("validation", validate(id));
    return app;
  }

  @Transactional
  public Map<String, Object> create(Map<String, Object> actor, Map<String, String> body) {
    if (!"APPLICANT".equals(actor.get("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    long programId = Long.parseLong(required(body, "program_id", 20));
    var program = programs.get(programId);
    if (LocalDate.parse(program.get("deadline").toString()).isBefore(LocalDate.now()))
      throw bad("The program deadline has passed.");
    String campus = body.getOrDefault("campus", program.get("campus").toString()),
        term = body.getOrDefault("term", program.get("term").toString());
    if (!offered(program, campus, term)) throw bad("Select an offered campus and term.");
    String initial =
        write(
            Map.of(
                "full_name",
                actor.get("first_name") + " " + actor.get("last_name"),
                "email",
                actor.get("email"),
                "phone",
                actor.get("phone")));
    long id =
        Database.insert(
            db,
            "INSERT INTO applications(account_id,program_id,campus,term,details,program_snapshot)"
                + " VALUES(?,?,?,?,?,?)",
            actor.get("id"),
            programId,
            campus,
            term,
            initial,
            programs.snapshot(programId));
    message(id, "Application draft created.");
    return get(id, actor);
  }

  private boolean offered(Map<String, Object> program, String campus, String term) {
    return ((List<?>) program.get("offerings"))
        .stream()
            .anyMatch(
                o ->
                    o instanceof Map<?, ?> row
                        && campus.equals(row.get("campus"))
                        && term.equals(row.get("term")));
  }

  private String write(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception e) {
      throw bad("Invalid application data.");
    }
  }

  private String text(Map<?, ?> map, String key, int max) {
    Object value = map.get(key);
    String result = value == null ? "" : value.toString().trim();
    if (result.length() > max) throw bad(key + " is too long (maximum " + max + ").");
    return result;
  }

  private void email(String value) {
    if (!value.isBlank() && !value.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
      throw bad("Invalid email address.");
  }

  private void date(String value, String label, boolean futureAllowed) {
    if (value.isBlank()) return;
    LocalDate parsed = LocalDate.parse(value);
    if (parsed.getYear() < 1900 || (!futureAllowed && parsed.isAfter(LocalDate.now())))
      throw bad("Invalid " + label + ".");
  }

  private void number(String value, String label, BigDecimal min, BigDecimal max) {
    if (value.isBlank()) return;
    var n = new BigDecimal(value);
    if (n.compareTo(min) < 0 || n.compareTo(max) > 0)
      throw bad(label + " is outside the allowed range.");
  }

  @Transactional
  public Map<String, Object> save(long id, Map<String, Object> actor, Map<String, Object> body) {
    var app = locked(id, actor, version(body));
    if (!(body.get("details") instanceof Map<?, ?> incoming))
      throw bad("Application details are required.");
    // Retain old free-text fields on upgrade; do not accept arbitrary new top-level fields.
    var d = details(app);
    for (String key : FIELDS) {
      if (!incoming.containsKey(key)) continue;
      if (key.equals("supplemental_answers")) {
        if (!(incoming.get(key) instanceof List<?> answers)
            || answers.size() > 20
            || answers.stream()
                .anyMatch(a -> !(a instanceof String) || a.toString().length() > 4000))
          throw bad("Invalid supplemental answers.");
        d.put(key, answers);
      } else
        d.put(
            key,
            text(
                incoming,
                key,
                key.equals("statement") || key.endsWith("details") || key.equals("legacy_notes")
                    ? 4000
                    : 300));
    }
    email(Objects.toString(d.get("email"), ""));
    date(Objects.toString(d.get("date_of_birth"), ""), "date of birth", false);
    for (String key :
        List.of(
            "military",
            "tuition",
            "international",
            "sponsor",
            "ta_ra",
            "funding",
            "scholarship_sufficient")) {
      String value = Objects.toString(d.get(key), "");
      if (!value.isBlank() && !List.of("Yes", "No").contains(value))
        throw bad("Select Yes or No for " + key + ".");
    }
    String ethnicity = Objects.toString(d.get("ethnicity"), "");
    if (!ethnicity.isBlank()
        && !List.of(
                "Caucasian",
                "Hispanic",
                "Black",
                "European",
                "Asian",
                "Indian",
                "American Indian",
                "Arabic/Middle Eastern",
                "Other")
            .contains(ethnicity)) throw bad("Select a listed ethnicity.");
    String campus = text(body, "campus", 30), term = text(body, "term", 80);
    var program = programs.snapshotData(app);
    if (!offered(program, campus, term)) throw bad("Select an offered campus and term.");
    String serialized = write(d);
    if (serialized.length() > 100000) throw bad("Application details are too large.");
    db.update(
        "UPDATE applications SET details=?,campus=?,term=? WHERE id=?",
        serialized,
        campus,
        term,
        id);
    saveEducation(id, body.get("education"));
    saveReferences(id, body.get("references"));
    // Submitted applications may be amended, but must remain complete.
    if (!"IN_PROCESS".equals(app.get("status"))) {
      var errors = validate(id);
      if (!errors.isEmpty()) throw new ValidationFailure(errors);
    }
    touch(id);
    message(
        id,
        "Application "
            + ("IN_PROCESS".equals(app.get("status"))
                ? "draft saved."
                : "updated after submission."));
    return get(id, actor);
  }

  static Long version(Map<String, ?> body) {
    Object v = body.get("version");
    return v == null ? null : Long.parseLong(v.toString());
  }

  private List<Map<?, ?>> rows(Object value, String label, int max) {
    if (!(value instanceof List<?> list) || list.size() > max)
      throw bad("Provide at most " + max + " " + label + " rows.");
    List<Map<?, ?>> result = new ArrayList<>();
    for (Object row : list) {
      if (!(row instanceof Map<?, ?> map)) throw bad("Invalid " + label + " row.");
      result.add(map);
    }
    return result;
  }

  private void saveEducation(long applicationId, Object value) {
    Set<Long> retained = new HashSet<>();
    int position = 0;
    for (var row : rows(value, "education", 20)) {
      String name = text(row, "degree_name", 200),
          university = text(row, "university", 200),
          type = text(row, "degree_type", 100),
          credits = text(row, "credits", 20),
          start = text(row, "start_date", 10),
          end = text(row, "end_date", 10),
          gpa = text(row, "gpa", 20);
      date(start, "degree start date", false);
      date(end, "degree completion date", true);
      if (!start.isEmpty()
          && !end.isEmpty()
          && LocalDate.parse(end).isBefore(LocalDate.parse(start)))
        throw bad("Degree completion cannot precede its start.");
      number(credits, "Credits", BigDecimal.ZERO, new BigDecimal("1000"));
      number(gpa, "GPA", BigDecimal.ZERO, new BigDecimal("4"));
      String supplied = text(row, "id", 20);
      long rowId;
      if (supplied.isBlank())
        rowId =
            Database.insert(
                db,
                "INSERT INTO"
                    + " education(application_id,position,degree_name,university,degree_type,credits,start_date,end_date,gpa)"
                    + " VALUES(?,?,?,?,?,?,?,?,?)",
                applicationId,
                position,
                name,
                university,
                type,
                credits,
                start,
                end,
                gpa);
      else {
        rowId = Long.parseLong(supplied);
        if (!retained.add(rowId)
            || db.update(
                    "UPDATE education SET"
                        + " position=?,degree_name=?,university=?,degree_type=?,credits=?,start_date=?,end_date=?,gpa=?"
                        + " WHERE id=? AND application_id=?",
                    position,
                    name,
                    university,
                    type,
                    credits,
                    start,
                    end,
                    gpa,
                    rowId,
                    applicationId)
                != 1)
          throw bad("Education record does not belong to this application or is duplicated.");
      }
      retained.add(rowId);
      position++;
    }
    for (var existing :
        db.queryForList("SELECT id FROM education WHERE application_id=?", applicationId)) {
      long id = ((Number) existing.get("id")).longValue();
      if (!retained.contains(id)) {
        db.update("DELETE FROM documents WHERE education_id=?", id);
        db.update("DELETE FROM education WHERE id=?", id);
      }
    }
  }

  private void saveReferences(long applicationId, Object value) {
    Set<Long> retained = new HashSet<>();
    Set<String> emails = new HashSet<>();
    int position = 0;
    for (var row : rows(value, "reference", 10)) {
      String name = text(row, "full_name", 200),
          title = text(row, "title", 200),
          affiliation = text(row, "affiliation", 200),
          email = text(row, "email", 200).toLowerCase(Locale.ROOT),
          phone = text(row, "phone", 50);
      email(email);
      if (!email.isBlank() && !emails.add(email))
        throw bad("Each reference must have a distinct email address.");
      String supplied = text(row, "id", 20);
      long id;
      if (supplied.isBlank())
        id =
            Database.insert(
                db,
                "INSERT INTO"
                    + " applicant_references(application_id,position,full_name,title,affiliation,email,phone)"
                    + " VALUES(?,?,?,?,?,?,?)",
                applicationId,
                position,
                name,
                title,
                affiliation,
                email,
                phone);
      else {
        id = Long.parseLong(supplied);
        if (!retained.add(id)) throw bad("Duplicate reference record.");
        var old =
            db.queryForList(
                "SELECT * FROM applicant_references WHERE id=? AND application_id=?",
                id,
                applicationId);
        if (old.isEmpty()) throw bad("Reference does not belong to this application.");
        if (!email.equals(old.get(0).get("email"))) {
          if (received(id))
            throw bad("Cannot change the email of a reference whose letter has been received.");
          db.update("UPDATE invitations SET revoked=TRUE WHERE reference_id=?", id);
        }
        db.update(
            "UPDATE applicant_references SET"
                + " position=?,full_name=?,title=?,affiliation=?,email=?,phone=? WHERE id=?",
            position,
            name,
            title,
            affiliation,
            email,
            phone,
            id);
      }
      retained.add(id);
      position++;
    }
    for (var old :
        db.queryForList(
            "SELECT id FROM applicant_references WHERE application_id=?", applicationId)) {
      long id = ((Number) old.get("id")).longValue();
      if (!retained.contains(id)) {
        if (received(id))
          throw bad("Cannot remove a reference whose confidential letter has been received.");
        db.update("UPDATE invitations SET revoked=TRUE WHERE reference_id=?", id);
        db.update("DELETE FROM applicant_references WHERE id=?", id);
      }
    }
  }

  boolean received(long referenceId) {
    return db.queryForObject(
            "SELECT COUNT(*) FROM reference_letters l JOIN invitations i ON i.id=l.invitation_id"
                + " WHERE i.reference_id=?",
            Integer.class,
            referenceId)
        > 0;
  }

  public List<String> validate(long id) {
    var app = db.queryForMap("SELECT * FROM applications WHERE id=?", id);
    var d = details(app);
    var program = programs.snapshotData(app);
    List<String> errors = new ArrayList<>();
    for (String key :
        List.of(
            "full_name",
            "mailing_address",
            "email",
            "phone",
            "date_of_birth",
            "citizenship",
            "country_of_birth",
            "residence",
            "military",
            "tuition",
            "ethnicity",
            "international",
            "sponsor",
            "ta_ra",
            "funding"))
      if (Objects.toString(d.get(key), "").isBlank())
        errors.add("Complete " + key.replace('_', ' ') + ".");
    var education = db.queryForList("SELECT * FROM education WHERE application_id=?", id);
    if (education.isEmpty()) errors.add("Add at least one education record.");
    int n = 0;
    for (var e : education) {
      n++;
      for (String key :
          List.of(
              "degree_name",
              "university",
              "degree_type",
              "credits",
              "start_date",
              "end_date",
              "gpa"))
        if (Objects.toString(e.get(key), "").isBlank())
          errors.add("Education " + n + ": complete " + key.replace('_', ' ') + ".");
      if (db.queryForObject(
              "SELECT COUNT(*) FROM documents WHERE education_id=? AND category='TRANSCRIPT'",
              Integer.class,
              e.get("id"))
          == 0) errors.add("Education " + n + ": upload a transcript.");
    }
    var references =
        db.queryForList("SELECT * FROM applicant_references WHERE application_id=?", id);
    if (references.size() < 3) errors.add("Provide at least three references.");
    n = 0;
    for (var r : references) {
      n++;
      for (String key : List.of("full_name", "title", "affiliation", "email", "phone"))
        if (Objects.toString(r.get(key), "").isBlank())
          errors.add("Reference " + n + ": complete " + key.replace('_', ' ') + ".");
    }
    if (!hasDocument(id, "CV")) errors.add("Upload a CV or resume.");
    if (Objects.toString(d.get("statement"), "").isBlank() && !hasDocument(id, "STATEMENT"))
      errors.add("Enter or upload a personal statement.");
    for (String key : List.of("sponsor", "ta_ra"))
      if ("Yes".equals(d.get(key)) && Objects.toString(d.get(key + "_details"), "").isBlank())
        errors.add("Provide " + key.replace('_', ' ') + " details.");
    if ("Yes".equals(d.get("funding"))
        && Objects.toString(d.get("scholarship_sufficient"), "").isBlank())
      errors.add("Indicate whether a tuition scholarship would be sufficient.");
    if ("Yes".equals(d.get("international"))) {
      String month = Objects.toString(d.get("english_test_date"), "");
      try {
        var date = java.time.YearMonth.parse(month);
        if (date.isAfter(java.time.YearMonth.now()))
          errors.add("English proficiency test month cannot be in the future.");
      } catch (Exception invalid) {
        errors.add("Enter English proficiency test month/year.");
      }
      if (Objects.toString(d.get("english_score"), "").isBlank())
        errors.add("Enter an English proficiency score.");
      if (!hasDocument(id, "ENGLISH_PROOF")) errors.add("Upload proof of English proficiency.");
    }
    var questions =
        Objects.toString(program.get("questions"), "")
            .lines()
            .filter(line -> !line.isBlank())
            .toList();
    var answers = d.get("supplemental_answers") instanceof List<?> list ? list : List.of();
    for (int i = 0; i < questions.size(); i++)
      if (answers.size() <= i || Objects.toString(answers.get(i), "").isBlank())
        errors.add("Answer program question " + (i + 1) + ".");
    if (new BigDecimal(program.get("fee").toString()).signum() > 0
        && !"SIMULATED_PAID".equals(app.get("payment_status")))
      errors.add("Complete the simulated application fee payment.");
    if (!offered(
        program, Objects.toString(app.get("campus"), ""), Objects.toString(app.get("term"), "")))
      errors.add("Choose a valid campus and term.");
    return errors;
  }

  private boolean hasDocument(long id, String category) {
    return db.queryForObject(
            "SELECT COUNT(*) FROM documents WHERE application_id=? AND category=?",
            Integer.class,
            id,
            category)
        > 0;
  }

  @Transactional
  public Map<String, Object> submit(long id, Map<String, Object> actor, Long version) {
    var app = locked(id, actor, version);
    var program = programs.snapshotData(app);
    if (!"IN_PROCESS".equals(app.get("status")))
      throw bad("This application has already been submitted.");
    if (LocalDate.parse(program.get("deadline").toString()).isBefore(LocalDate.now()))
      throw bad("The application deadline has passed.");
    var errors = validate(id);
    if (!errors.isEmpty()) throw new ValidationFailure(errors);
    db.update(
        "UPDATE applications SET status='SUBMITTED',submitted_at=CURRENT_TIMESTAMP WHERE id=?", id);
    touch(id);
    message(id, "Application submitted successfully. Your submission date has been recorded.");
    return get(id, actor);
  }

  @Transactional
  public Map<String, Object> payment(long id, Map<String, Object> actor, Long version) {
    var app = locked(id, actor, version);
    if ("SIMULATED_PAID".equals(app.get("payment_status")))
      throw bad("A simulated receipt already exists.");
    var fee = new BigDecimal(programs.snapshotData(app).get("fee").toString());
    db.update(
        "UPDATE applications SET payment_status='SIMULATED_PAID',payment_amount=?,payment_receipt=?"
            + " WHERE id=?",
        fee,
        "SIM-" + UUID.randomUUID(),
        id);
    touch(id);
    message(id, "Application fee marked paid in the course simulation. No money was charged.");
    return get(id, actor);
  }

  @Transactional(rollbackFor = IOException.class)
  public Map<String, Object> upload(
      long id,
      Map<String, Object> actor,
      Long version,
      String category,
      Long educationId,
      MultipartFile file)
      throws IOException {
    locked(id, actor, version);
    if (!Set.of("TRANSCRIPT", "CV", "STATEMENT", "ENGLISH_PROOF", "OTHER").contains(category))
      throw bad("Invalid document category.");
    if (category.equals("TRANSCRIPT")) {
      if (educationId == null
          || db.queryForObject(
                  "SELECT COUNT(*) FROM education WHERE id=? AND application_id=?",
                  Integer.class,
                  educationId,
                  id)
              != 1) throw bad("Save and select the matching education record first.");
    } else if (educationId != null)
      throw bad("Only transcripts can be linked to education records.");
    var upload = files.validate(file);
    if (category.equals("TRANSCRIPT"))
      db.update(
          "DELETE FROM documents WHERE application_id=? AND category=? AND education_id=?",
          id,
          category,
          educationId);
    else if (!category.equals("OTHER"))
      db.update("DELETE FROM documents WHERE application_id=? AND category=?", id, category);
    if (db.queryForObject(
            "SELECT COUNT(*) FROM documents WHERE application_id=?", Integer.class, id)
        >= 30) throw bad("Maximum 30 documents per application.");
    Database.insert(
        db,
        "INSERT INTO"
            + " documents(application_id,education_id,category,file_name,media_type,content,size_bytes)"
            + " VALUES(?,?,?,?,?,?,?)",
        id,
        educationId,
        category,
        upload.name(),
        upload.mediaType(),
        upload.bytes(),
        upload.bytes().length);
    touch(id);
    message(id, category.replace('_', ' ') + " document uploaded.");
    return get(id, actor);
  }

  public Map<String, Object> download(long id, long documentId, Map<String, Object> actor) {
    accounts.application(id, actor);
    var docs =
        db.queryForList("SELECT * FROM documents WHERE id=? AND application_id=?", documentId, id);
    if (docs.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return docs.get(0);
  }

  @Transactional
  public Map<String, Object> deleteDocument(
      long id, long documentId, Map<String, Object> actor, Long version) {
    var app = locked(id, actor, version);
    if (!"IN_PROCESS".equals(app.get("status")))
      throw bad(
          "Replace submitted documents by uploading a new version; required documents cannot be"
              + " deleted after submission.");
    if (db.update("DELETE FROM documents WHERE id=? AND application_id=?", documentId, id) != 1)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    touch(id);
    return get(id, actor);
  }

  public static class ValidationFailure extends RuntimeException {
    private final List<String> errors;

    ValidationFailure(List<String> errors) {
      super("Complete the required items before submitting or updating this application.");
      this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
      return errors;
    }
  }
}
