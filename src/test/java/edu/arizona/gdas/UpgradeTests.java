package edu.arizona.gdas;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class UpgradeTests {
  @TempDir Path directory;

  @Test
  void originalFileDatabasePreservesAccountsDraftsAndDocumentsAcrossRepeatedUpgrade()
      throws Exception {
    String url =
        "jdbc:h2:file:"
            + directory.resolve("original").toAbsolutePath()
            + ";DATABASE_TO_LOWER=TRUE";
    var source = new DriverManagerDataSource(url, "sa", "");
    new ResourceDatabasePopulator(new ClassPathResource("v01-schema.sql")).execute(source);
    var db = new JdbcTemplate(source);
    var encoder = new BCryptPasswordEncoder();
    db.update(
        "INSERT INTO"
            + " accounts(username,password_hash,first_name,last_name,email,phone,question1,answer1,question2,answer2,approved)"
            + " VALUES(?,?,?,?,?,?,?,?,?,?,TRUE)",
        "legacy",
        encoder.encode("Original-password-403"),
        "Original",
        "Student",
        "original@example.test",
        "555-0100",
        "Q1",
        encoder.encode("one"),
        "Q2",
        encoder.encode("two"));
    db.update(
        "INSERT INTO"
            + " programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact)"
            + " VALUES('Original program','Masters','Engineering','Original"
            + " description','Main','Fall 2027','Original requirements','2027-06-01',90,'Original"
            + " question','contact@example.test')");
    String details =
        "{\"full_name\":\"Original Student\",\"degree\":\"BS Computer"
            + " Science\",\"references\":\"Original reference notes\",\"statement\":\"Original"
            + " essay\"}";
    db.update("INSERT INTO applications(account_id,program_id,details) VALUES(1,1,?)", details);
    // Reopening the file creates new connections, as when upgrading the user's stopped app.
    source = new DriverManagerDataSource(url, "sa", "");
    db = new JdbcTemplate(source);
    for (int i = 0; i < 2; i++) {
      new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(source);
      var accounts = new AdmissionsService(db, encoder, new SessionTracker());
      var mapper =
          new ObjectMapper()
              .disable(
                  com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
      var programs = new ProgramService(db, accounts, mapper);
      new DataUpgrade(db, programs).run();
    }
    assertEquals(
        details, db.queryForObject("SELECT details FROM applications WHERE id=1", String.class));
    assertEquals(
        "Main", db.queryForObject("SELECT campus FROM applications WHERE id=1", String.class));
    assertEquals(
        "Fall 2027", db.queryForObject("SELECT term FROM applications WHERE id=1", String.class));
    assertEquals(0L, db.queryForObject("SELECT version FROM applications WHERE id=1", Long.class));
    assertNotNull(
        db.queryForObject("SELECT program_snapshot FROM applications WHERE id=1", String.class));
    assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM program_offerings", Integer.class));
    assertTrue(
        encoder.matches(
            "Original-password-403",
            db.queryForObject(
                "SELECT password_hash FROM accounts WHERE username='legacy'", String.class)));
    var accounts = new AdmissionsService(db, encoder, new SessionTracker());
    assertEquals(
        "legacy", accounts.authenticate("legacy", "Original-password-403").get("username"));
    var mapper =
        new ObjectMapper()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    var apps =
        new ApplicationService(
            db, accounts, new ProgramService(db, accounts, mapper), new FilesService(), mapper);
    assertTrue(
        apps.get(1, accounts.account("legacy"))
            .get("details")
            .toString()
            .contains("Original reference notes"));
    db.update("SHUTDOWN");
  }
}
