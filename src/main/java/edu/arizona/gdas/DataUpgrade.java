package edu.arizona.gdas;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Idempotent backfill. Old draft JSON is retained verbatim for review/import. */
@Component
@Order(20)
public class DataUpgrade implements CommandLineRunner {
  private final JdbcTemplate db;
  private final ProgramService programs;

  public DataUpgrade(JdbcTemplate db, ProgramService programs) {
    this.db = db;
    this.programs = programs;
  }

  @Override
  @Transactional
  public void run(String... args) {
    db.update(
        "INSERT INTO program_offerings(program_id,campus,term) SELECT p.id,p.campus,p.term FROM"
            + " programs p WHERE NOT EXISTS(SELECT 1 FROM program_offerings o WHERE"
            + " o.program_id=p.id)");
    for (var app : db.queryForList("SELECT * FROM applications WHERE program_snapshot IS NULL")) {
      var program = programs.get(((Number) app.get("program_id")).longValue());
      db.update(
          "UPDATE applications SET"
              + " program_snapshot=?,campus=COALESCE(campus,?),term=COALESCE(term,?) WHERE id=? AND"
              + " program_snapshot IS NULL",
          programs.snapshot(((Number) app.get("program_id")).longValue()),
          program.get("campus"),
          program.get("term"),
          app.get("id"));
    }
  }
}
