package edu.arizona.gdas;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.boot.CommandLineRunner;
@Component
@org.springframework.core.annotation.Order(0)
public class SeedData implements CommandLineRunner {
 final AdmissionsService s; public SeedData(AdmissionsService s){this.s=s;}
 public void run(String...args){
  String pass=System.getenv("GDAS_ADMIN_PASSWORD");
  if(s.database().queryForObject("SELECT COUNT(*) FROM accounts",Integer.class)==0){
   if(pass==null)throw new IllegalStateException("First run requires GDAS_ADMIN_PASSWORD (12+ characters). See README.");
   s.register(Map.of("username","admin","password",pass,"first_name","Course","last_name","Administrator","email","admin@example.test","phone","000-000-0000","question1","Bootstrap recovery disabled","answer1",java.util.UUID.randomUUID().toString(),"question2","Use administrator maintenance","answer2",java.util.UUID.randomUUID().toString()));
   s.database().update("UPDATE accounts SET role='ADMIN',approved=TRUE WHERE username='admin'");
  }
  if(s.database().queryForObject("SELECT COUNT(*) FROM programs",Integer.class)==0){
   for(String[] data:new String[][]{{"Software Engineering","Masters","Engineering","Online"},{"Computer Science","Doctorate","Science","Main"},{"Systems Engineering","Masters","Engineering","Distance"}})
    s.database().update("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact) VALUES(?,?,?,?,?,?,?,?,?,?,?)",data[0],data[1],data[2],"Emulated course data; not an official UA program listing.",data[3],"Fall 2027","Degree history, transcript, personal statement, CV and three references.",java.sql.Date.valueOf("2027-06-01"),90,"Describe your academic goals.","admissions@example.test");
  }
  s.database().update("INSERT INTO program_offerings(program_id,campus,term) SELECT p.id,p.campus,p.term FROM programs p WHERE NOT EXISTS (SELECT 1 FROM program_offerings o WHERE o.program_id=p.id)");
 }
}
