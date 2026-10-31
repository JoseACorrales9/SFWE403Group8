package edu.arizona.gdas;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.bad;

/** Program-template creation and explicitly delegated advisor permissions. */
@Service
public class ProgramService {
    public record Offering(String campus, String term) {}
    public record ProgramInput(Long id, String name, String level, String college,
            String description, String campus, String term, List<Offering> offerings,
            String requirements, String deadline, BigDecimal fee, String questions,
            String other_requirements, String contact) {}
    public record AccessInput(List<String> colleges, List<Long> program_ids) {}
    private final JdbcTemplate db;
    public ProgramService(JdbcTemplate db) { this.db = db; }

    static String text(String value, String label, int max, boolean required) {
        String v = value == null ? "" : value.trim();
        if ((required && v.isEmpty()) || v.length() > max)
            throw bad("Provide a valid " + label + " (maximum " + max + " characters).");
        return v;
    }
    private static boolean admin(Map<String,Object> actor) { return "ADMIN".equals(actor.get("role")); }
    private static void forbidden() { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Program permission required."); }
    public List<String> colleges(long id) {
        return db.queryForList("SELECT college FROM advisor_colleges WHERE account_id=? ORDER BY college", String.class, id);
    }
    public List<Long> assignments(long id) {
        return db.queryForList("SELECT program_id FROM program_advisors WHERE account_id=? ORDER BY program_id", Long.class, id);
    }
    public Map<String,Object> access(Map<String,Object> actor) {
        long id = ((Number) actor.get("id")).longValue();
        boolean advisor = "ADVISOR".equals(actor.get("role"));
        var allowed = advisor ? colleges(id) : List.<String>of();
        return Map.of("can_create", admin(actor) || !allowed.isEmpty(), "colleges", allowed,
                "program_ids", advisor ? assignments(id) : List.<Long>of());
    }
    public boolean canEdit(Map<String,Object> actor, long id) {
        return admin(actor) || ("ADVISOR".equals(actor.get("role")) &&
                db.queryForObject("SELECT COUNT(*) FROM program_advisors WHERE account_id=? AND program_id=?",
                        Integer.class, actor.get("id"), id) > 0);
    }
    public List<Offering> offerings(long id) {
        return db.query("SELECT campus,term FROM program_offerings WHERE program_id=? ORDER BY campus,term",
                (rs, n) -> new Offering(rs.getString(1), rs.getString(2)), id);
    }
    public List<Map<String,Object>> catalog(Map<String,Object> actor) {
        var rows = db.queryForList("SELECT * FROM programs ORDER BY name,id");
        for (var row : rows) {
            long id = ((Number) row.get("id")).longValue();
            row.put("offerings", offerings(id));
            row.put("can_edit", canEdit(actor, id));
        }
        return rows;
    }

    @Transactional
    public Map<String,Object> save(Map<String,Object> actor, ProgramInput input) {
        if (!admin(actor) && !"ADVISOR".equals(actor.get("role"))) forbidden();
        if (input.id() != null && !canEdit(actor, input.id())) forbidden();
        String college = text(input.college(), "college", 200, true);
        if (!admin(actor)) {
            if (input.id() == null) {
                if (!colleges(((Number) actor.get("id")).longValue()).contains(college)) forbidden();
            } else {
                var old = db.queryForList("SELECT college FROM programs WHERE id=?", input.id());
                if (old.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                // Assignments permit editing an existing program, but never moving it to another college.
                if (!college.equals(old.get(0).get("college"))) forbidden();
            }
        }
        String name = text(input.name(), "program name", 200, true);
        String level = text(input.level(), "degree level", 30, true);
        if (!List.of("Masters", "Doctorate").contains(level)) throw bad("Choose Masters or Doctorate.");
        String description = text(input.description(), "description", 4000, true);
        String requirements = text(input.requirements(), "degree requirements", 4000, true);
        String questions = text(input.questions(), "supplemental questions", 4000, false);
        String other = text(input.other_requirements(), "other specific requirements", 4000, false);
        String contact = text(input.contact(), "contact information", 200, true);
        LocalDate deadline;
        try { deadline = LocalDate.parse(text(input.deadline(), "deadline", 10, true)); }
        catch (java.time.format.DateTimeParseException e) { throw bad("Enter a valid deadline (YYYY-MM-DD)."); }
        // Past deadlines remain valid for maintaining closed/historical program templates.
        BigDecimal fee = input.fee();
        if (fee == null || fee.signum() < 0 || fee.compareTo(new BigDecimal("99999999.99")) > 0)
            throw bad("Fee must be between 0.00 and 99999999.99.");
        try { fee = fee.setScale(2, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException e) { throw bad("Fee may have at most two decimal places."); }
        List<Offering> requested = input.offerings();
        // Compatibility with the v0.1 single-campus API. An explicitly empty list is invalid.
        if (requested == null) requested = List.of(new Offering(input.campus(), input.term()));
        if (requested.isEmpty() || requested.size() > 24) throw bad("Provide between 1 and 24 campus/term offerings.");
        var offered = new LinkedHashSet<Offering>();
        for (var row : requested) {
            if (row == null) throw bad("Provide a campus and term for every offering.");
            String campus = text(row.campus(), "campus", 30, true);
            String term = text(row.term(), "term", 80, true);
            if (!List.of("Main", "Online", "Distance").contains(campus)) throw bad("Choose Main, Online or Distance.");
            if (!offered.add(new Offering(campus, term))) throw bad("Duplicate campus/term offering.");
        }
        var first = offered.iterator().next();
        Object[] values = {name, level, college, description, first.campus(), first.term(), requirements,
                java.sql.Date.valueOf(deadline), fee, questions, other, contact};
        long id;
        if (input.id() == null) {
            var key = new GeneratedKeyHolder();
            db.update(connection -> {
                var stmt = connection.prepareStatement("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,other_requirements,contact) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)", new String[]{"id"});
                for (int i = 0; i < values.length; i++) stmt.setObject(i + 1, values[i]);
                return stmt;
            }, key);
            id = Objects.requireNonNull(key.getKey()).longValue();
        } else {
            id = input.id();
            var used = db.query("SELECT DISTINCT campus,term FROM applications WHERE program_id=?",
                    (rs, n) -> new Offering(rs.getString(1), rs.getString(2)), id);
            if (!offered.containsAll(used)) throw bad("An offering used by an application cannot be removed.");
            var args = new ArrayList<Object>(Arrays.asList(values)); args.add(id);
            if (db.update("UPDATE programs SET name=?,level=?,college=?,description=?,campus=?,term=?,requirements=?,deadline=?,fee=?,questions=?,other_requirements=?,contact=? WHERE id=?", args.toArray()) == 0)
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var existing = offerings(id);
        for (var row : offered) if (!existing.contains(row))
            db.update("INSERT INTO program_offerings(program_id,campus,term) VALUES(?,?,?)", id, row.campus(), row.term());
        for (var row : existing) if (!offered.contains(row))
            db.update("DELETE FROM program_offerings WHERE program_id=? AND campus=? AND term=?", id, row.campus(), row.term());
        if (input.id() == null && !admin(actor))
            db.update("INSERT INTO program_advisors(account_id,program_id) VALUES(?,?)", actor.get("id"), id);
        return Map.of("id", id);
    }

    @Transactional
    public void setAccess(long accountId, AccessInput input) {
        var users = db.queryForList("SELECT role FROM accounts WHERE id=?", accountId);
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!"ADVISOR".equals(users.get(0).get("role"))) throw bad("Save the ADVISOR role before assigning program access.");
        if (input.colleges() == null || input.program_ids() == null || input.colleges().size() > 50 || input.program_ids().size() > 200)
            throw bad("Provide colleges and assigned program IDs within the supported limits.");
        var colleges = new LinkedHashSet<String>();
        for (String c : input.colleges()) colleges.add(text(c, "college", 200, true));
        var ids = new LinkedHashSet<Long>(input.program_ids());
        for (Long id : ids) if (id == null || db.queryForObject("SELECT COUNT(*) FROM programs WHERE id=?", Integer.class, id) != 1)
            throw bad("Assigned program does not exist.");
        db.update("DELETE FROM advisor_colleges WHERE account_id=?", accountId);
        db.update("DELETE FROM program_advisors WHERE account_id=?", accountId);
        for (String c : colleges) db.update("INSERT INTO advisor_colleges(account_id,college) VALUES(?,?)", accountId, c);
        for (Long id : ids) db.update("INSERT INTO program_advisors(account_id,program_id) VALUES(?,?)", accountId, id);
    }
}
