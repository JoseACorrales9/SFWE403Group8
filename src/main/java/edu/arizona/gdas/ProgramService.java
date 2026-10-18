package edu.arizona.gdas;

import static edu.arizona.gdas.AdmissionsService.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProgramService {
  private final JdbcTemplate db;
  private final AdmissionsService accounts;
  private final ObjectMapper json;

  public ProgramService(JdbcTemplate db, AdmissionsService accounts, ObjectMapper json) {
    this.db = db;
    this.accounts = accounts;
    this.json = json;
  }

  public Map<String, Object> get(long id) {
    var rows = db.queryForList("SELECT * FROM programs WHERE id=?", id);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var p = new LinkedHashMap<>(rows.get(0));
    var offerings =
        db.queryForList(
            "SELECT campus,term FROM program_offerings WHERE program_id=? ORDER BY campus,term",
            id);
    if (offerings.isEmpty())
      offerings = List.of(Map.of("campus", p.get("campus"), "term", p.get("term")));
    p.put("offerings", offerings);
    return p;
  }

  public List<Map<String, Object>> list(Map<String, Object> actor) {
    return db.queryForList("SELECT id FROM programs ORDER BY name").stream()
        .map(
            row -> {
              var p = get(((Number) row.get("id")).longValue());
              p.put("can_manage", canManage(actor, ((Number) p.get("id")).longValue()));
              return p;
            })
        .toList();
  }

  public boolean canManage(Map<String, Object> actor, long id) {
    return "ADMIN".equals(actor.get("role"))
        || ("ADVISOR".equals(actor.get("role"))
            && db.queryForObject(
                    "SELECT COUNT(*) FROM program_advisors WHERE program_id=? AND account_id=?",
                    Integer.class,
                    id,
                    actor.get("id"))
                > 0);
  }

  public String snapshot(long id) {
    try {
      return json.writeValueAsString(get(id));
    } catch (Exception e) {
      throw new IllegalStateException("Cannot serialize program", e);
    }
  }

  public Map<String, Object> snapshotData(Map<String, Object> app) {
    Object snapshot = app.get("program_snapshot");
    if (snapshot == null || snapshot.toString().isBlank())
      return get(((Number) app.get("program_id")).longValue());
    try {
      return json.readValue(
          snapshot.toString(), new TypeReference<LinkedHashMap<String, Object>>() {});
    } catch (Exception e) {
      throw new IllegalStateException("Cannot read saved program", e);
    }
  }

  @Transactional
  public Map<String, Object> save(Map<String, Object> actor, Map<String, Object> body) {
    String role = actor.get("role").toString();
    if (!List.of("ADMIN", "ADVISOR").contains(role))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    var fields = new LinkedHashMap<String, String>();
    for (String key :
        List.of(
            "name",
            "level",
            "college",
            "description",
            "requirements",
            "deadline",
            "fee",
            "questions",
            "contact")) fields.put(key, Objects.toString(body.get(key), ""));
    String name = required(fields, "name", 200), level = required(fields, "level", 30);
    if (!List.of("Masters", "Doctorate").contains(level)) throw bad("Select Masters or Doctorate.");
    var fee = new BigDecimal(required(fields, "fee", 12));
    if (fee.signum() < 0 || fee.scale() > 2 || fee.compareTo(new BigDecimal("100000")) > 0)
      throw bad("Fee must be between 0 and 100000, with at most two decimal places.");
    var deadline = LocalDate.parse(required(fields, "deadline", 10));
    List<Map<String, String>> offerings = new ArrayList<>();
    if (body.get("offerings") instanceof List<?> values) {
      if (values.size() > 30) throw bad("Use at most 30 campus/term offerings.");
      for (Object value : values) {
        if (!(value instanceof Map<?, ?> row)) throw bad("Invalid offering.");
        String campus = Objects.toString(row.get("campus"), ""),
            term = Objects.toString(row.get("term"), "").trim();
        if (!List.of("Main", "Online", "Distance").contains(campus)
            || term.isEmpty()
            || term.length() > 80) throw bad("Choose a valid campus and term.");
        var offer = Map.of("campus", campus, "term", term);
        if (offerings.contains(offer)) throw bad("Duplicate campus/term offering.");
        offerings.add(offer);
      }
    }
    if (offerings.isEmpty()) throw bad("Add at least one campus/term offering.");
    String questions = fields.get("questions").trim();
    if (questions.length() > 4000 || questions.lines().filter(line -> !line.isBlank()).count() > 20)
      throw bad("Use at most 20 supplemental questions within 4000 characters.");
    Object[] values = {
      name,
      level,
      required(fields, "college", 200),
      required(fields, "description", 4000),
      offerings.get(0).get("campus"),
      offerings.get(0).get("term"),
      required(fields, "requirements", 4000),
      deadline,
      fee,
      questions,
      required(fields, "contact", 200)
    };
    long id;
    if (body.get("id") == null || body.get("id").toString().isBlank()) {
      id =
          Database.insert(
              db,
              "INSERT INTO"
                  + " programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact)"
                  + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
              values);
      if (role.equals("ADVISOR"))
        db.update(
            "INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)", id, actor.get("id"));
    } else {
      id = Long.parseLong(body.get("id").toString());
      if (!canManage(actor, id)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
      var args = new ArrayList<Object>(Arrays.asList(values));
      args.add(id);
      if (db.update(
              "UPDATE programs SET"
                  + " name=?,level=?,college=?,description=?,campus=?,term=?,requirements=?,deadline=?,fee=?,questions=?,contact=?"
                  + " WHERE id=?",
              args.toArray())
          == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    db.update("DELETE FROM program_offerings WHERE program_id=?", id);
    offerings.forEach(
        o ->
            db.update(
                "INSERT INTO program_offerings(program_id,campus,term) VALUES(?,?,?)",
                id,
                o.get("campus"),
                o.get("term")));
    return get(id);
  }

  public List<Map<String, Object>> advisors(long id, Map<String, Object> actor) {
    accounts.admin(actor);
    get(id);
    return db.queryForList(
        "SELECT a.id,a.username,a.first_name,a.last_name FROM accounts a JOIN program_advisors p ON"
            + " p.account_id=a.id WHERE p.program_id=?",
        id);
  }

  @Transactional
  public void assign(long id, long accountId, boolean assigned, Map<String, Object> actor) {
    accounts.admin(actor);
    get(id);
    if (assigned) {
      if (db.queryForObject(
              "SELECT COUNT(*) FROM accounts WHERE id=? AND role='ADVISOR' AND approved=TRUE",
              Integer.class,
              accountId)
          != 1) throw bad("Choose an approved advisor account.");
      if (db.queryForObject(
              "SELECT COUNT(*) FROM program_advisors WHERE program_id=? AND account_id=?",
              Integer.class,
              id,
              accountId)
          == 0)
        db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)", id, accountId);
    } else
      db.update("DELETE FROM program_advisors WHERE program_id=? AND account_id=?", id, accountId);
  }
}
