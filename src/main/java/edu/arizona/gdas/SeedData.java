package edu.arizona.gdas;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.boot.CommandLineRunner;
@Component
public class SeedData implements CommandLineRunner {
 final AdmissionsService s;
 final org.springframework.core.env.Environment environment;
 public SeedData(AdmissionsService s,org.springframework.core.env.Environment environment){this.s=s;this.environment=environment;}
 public void run(String...args){
  String pass=environment.getProperty("GDAS_ADMIN_PASSWORD");
  if(s.database().queryForObject("SELECT COUNT(*) FROM accounts",Integer.class)==0){
   if(pass==null)throw new IllegalStateException("First run requires GDAS_ADMIN_PASSWORD (12+ characters). See README.");
   s.register(Map.of("username","admin","password",pass,"first_name","Course","last_name","Administrator","email","admin@example.test","phone","000-000-0000","question1","Bootstrap recovery disabled","answer1",java.util.UUID.randomUUID().toString(),"question2","Use administrator maintenance","answer2",java.util.UUID.randomUUID().toString()));
   s.database().update("UPDATE accounts SET role='ADMIN',approved=TRUE WHERE username='admin'");
  }
  if(s.database().queryForObject("SELECT COUNT(*) FROM programs",Integer.class)==0){
   for(String[] data:new String[][]{{"Software Engineering","Masters","Engineering","Online"},{"Computer Science","Doctorate","Science","Main"},{"Systems Engineering","Masters","Engineering","Distance"}})
    s.database().update("INSERT INTO programs(name,level,college,description,campus,term,requirements,deadline,fee,questions,contact) VALUES(?,?,?,?,?,?,?,?,?,?,?)",data[0],data[1],data[2],"Emulated course data; not an official UA program listing.",data[3],"Fall 2027","Degree history, transcript, personal statement, CV and three references.",java.sql.Date.valueOf("2027-06-01"),90,"Describe your academic goals.","admissions@example.test");
  }
  if(s.database().queryForObject("SELECT COUNT(*) FROM scholarships",Integer.class)==0){
   var admins=s.database().queryForList("SELECT id FROM accounts WHERE role='ADMIN' ORDER BY id LIMIT 1",Long.class);
   if(!admins.isEmpty()){
    s.database().update(
     "INSERT INTO scholarships(created_by,college,name,description,selection_requirements,contact_name,contact_info,amount,disbursement_requirements,frequency,comments,award_year,max_awards,deadline,status,question_definitions,required_documents,custom_instructions) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
     admins.get(0),
     "Engineering",
     "College of Engineering Excellence Scholarship",
     "Emulated course scholarship supporting College of Engineering students with strong academic standing and technical leadership.",
     "Minimum 3.25 GPA, Engineering major, and personal statement.",
     "Engineering Scholarship Office",
     "scholarships@example.test",
     new java.math.BigDecimal("2500.00"),
     "Disbursed in two equal semester installments upon full-time enrollment verification.",
     "ANNUAL",
     "Example seeded scholarship (fictional course data).",
     2027,
     3,
     java.sql.Date.valueOf("2027-06-01"),
     "OPEN",
     "[{\"id\":\"goals\",\"label\":\"Engineering career goals\",\"type\":\"TEXT\",\"required\":true,\"max_length\":1000}]",
     "[\"ESSAY\"]",
     "Complete all applicant details and describe your engineering goals."
    );
   }
  }
 }
}

