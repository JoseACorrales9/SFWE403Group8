package edu.arizona.gdas;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import static org.junit.jupiter.api.Assertions.*;

class MigrationTests {
    DriverManagerDataSource source(){return new DriverManagerDataSource("jdbc:h2:mem:migration"+UUID.randomUUID()+";DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1","sa","");}
    @Test void freshDatabaseMigratesAndSecondRunIsIdempotent(){
        var ds=source();var flyway=Flyway.configure().dataSource(ds).load();
        assertEquals(2,flyway.migrate().migrationsExecuted);assertEquals(0,flyway.migrate().migrationsExecuted);
    }
    @Test void originalDatabaseKeepsRecordsAndBackfillsOfferings(){
        var ds=source();new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__original_schema.sql")).execute(ds);
        var db=new JdbcTemplate(ds);
        db.update("INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,question1,answer1,question2,answer2) VALUES('existing','hash','Old','Applicant','old@example.test','202-555-0100','q1','hash','q2','hash')");
        db.update("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact) VALUES('Old Program','Masters','Engineering','Original','Online','Fall 2027','Original requirements','2027-06-01',90,'Question','old@example.test')");
        db.update("INSERT INTO applications(account_id,program_id,details) VALUES(1,1,'{\"full_name\":\"Preserved\"}')");
        var flyway=Flyway.configure().dataSource(ds).baselineOnMigrate(true).baselineVersion("1").load();
        assertEquals(1,flyway.migrate().migrationsExecuted);
        var a=db.queryForMap("SELECT * FROM applications");assertEquals(1L,a.get("id"));assertTrue(a.get("details").toString().contains("Preserved"));
        assertEquals("Online",a.get("campus"));assertEquals("Fall 2027",a.get("term"));
        assertEquals("hash",db.queryForObject("SELECT password_hash FROM accounts",String.class));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM program_offerings",Integer.class));
        assertEquals("",db.queryForObject("SELECT other_requirements FROM programs",String.class));
        assertEquals(0,flyway.migrate().migrationsExecuted);
    }
    @Test void nonemptyDatabaseRequiresExplicitBaselineConsent(){
        var ds=source();new JdbcTemplate(ds).execute("CREATE TABLE unrelated(id INT)");
        assertThrows(org.flywaydb.core.api.FlywayException.class,()->Flyway.configure().dataSource(ds).load().migrate());
    }
}
