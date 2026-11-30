package edu.arizona.gdas;
import java.util.*;
import java.util.concurrent.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import static org.junit.jupiter.api.Assertions.*;

class ScaleTests {
 @Test void concurrentReportsOverTwoThousandApplicationsPreserveScopeAndCounts() throws Exception {
  var source=new DriverManagerDataSource("jdbc:h2:mem:scale;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1","sa","");
  new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(source);var db=new JdbcTemplate(source);
  db.update("INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,question1,answer1,question2,answer2,role,approved) VALUES('admin','unused','Admin','Test','admin@example.test','555','Q1','a','Q2','b','ADMIN',TRUE)");
  db.update("INSERT INTO accounts(username,password_hash,first_name,last_name,email,phone,question1,answer1,question2,answer2,role,approved) VALUES('advisor','unused','Advisor','Test','advisor@example.test','555','Q1','a','Q2','b','ADVISOR',TRUE)");
  for(int i=0;i<2;i++)db.update("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact) VALUES(?,'Masters','Engineering','Fictional program','Main','Fall 2027','Requirements','2027-06-01',90,'','contact@example.test')","Program "+i);
  long first=db.queryForObject("SELECT MIN(id) FROM programs",Long.class),second=db.queryForObject("SELECT MAX(id) FROM programs",Long.class);
  var admin=db.queryForMap("SELECT * FROM accounts WHERE username='admin'");var advisor=db.queryForMap("SELECT * FROM accounts WHERE username='advisor'");
  db.update("INSERT INTO program_advisors(program_id,account_id) VALUES(?,?)",first,advisor.get("id"));
  var batch=new ArrayList<Object[]>();for(int i=0;i<2000;i++)batch.add(new Object[]{admin.get("id"),i%2==0?first:second,"Main","Fall 2027","{\"full_name\":\"Fictional applicant "+i+"\",\"citizenship\":\"US\",\"education\":[{\"degree_type\":\"Bachelors\",\"gpa\":3.8}]}"});
  db.batchUpdate("INSERT INTO applications(account_id,program_id,campus,term,details) VALUES(?,?,?,?,?)",batch);
  var service=new ApplicationSearchService(db,new AccessControl(db),new ObjectMapper());
  assertEquals(1000,service.search(advisor,Map.of()).size());
  var pool=Executors.newFixedThreadPool(6);var tasks=new ArrayList<Callable<Double>>();
  for(int i=0;i<24;i++)tasks.add(()->{long start=System.nanoTime();assertEquals(50,service.search(advisor,Map.of("education.gpa__gte","3.5","limit","50")).size());return (System.nanoTime()-start)/1_000_000.0;});
  try{long start=System.nanoTime();var results=pool.invokeAll(tasks);var times=new ArrayList<Double>();for(var result:results)times.add(result.get());Collections.sort(times);System.out.printf(Locale.ROOT,"SCALE_CHECK applications=2000 concurrent_workers=6 requests=24 failures=0 elapsed_ms=%.1f median_ms=%.1f p95_ms=%.1f%n",(System.nanoTime()-start)/1_000_000.0,times.get(12),times.get(22));}finally{pool.shutdownNow();}
  var counts=service.analytics(admin,Map.of());assertEquals(2000,counts.get("total"));
 }
}
