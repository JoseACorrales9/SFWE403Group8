package edu.arizona.gdas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:programtests;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class ProgramTests {
    @Autowired AdmissionsService s;
    @Autowired ProgramService programs;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @BeforeEach void clean() {
        var db=s.database();
        for(String table:List.of("invitations","messages","emulated_reviewer_assignments","emulated_active_students","applications","advisor_colleges","program_advisors","program_offerings","programs"))db.update("DELETE FROM "+table);
        db.update("DELETE FROM accounts WHERE username<>'admin'");
    }
    void account(String name,String role) {
        s.register(Map.of("username",name,"password","Test-password-403","first_name","Test","last_name","Person","email",name+"@example.test","phone","202-555-0100","question1","First?","answer1","one","question2","Second?","answer2","two"));
        s.database().update("UPDATE accounts SET role=?,approved=TRUE WHERE username=?",role,name);
    }
    long accountId(String name){return ((Number)s.account(name).get("id")).longValue();}
    static Map<String,Object> valid() {
        var m=new LinkedHashMap<String,Object>();
        m.put("name","Test Systems");m.put("level","Masters");m.put("college","Engineering");
        m.put("description","A synthetic graduate program.");m.put("requirements","Transcript, CV and references.");
        m.put("deadline",LocalDate.now().plusYears(1).toString());m.put("fee","90.50");
        m.put("questions","Sponsor? TA/RA experience? Funding? International test month/year and proof?");
        m.put("other_requirements","Portfolio <required> & optional interview.");m.put("contact","Test office; program@example.test");
        m.put("offerings",List.of(Map.of("campus","Main","term","Fall 2030"),Map.of("campus","Online","term","Spring 2031")));
        return m;
    }
    long save(String actor,Map<String,Object> body) throws Exception {
        var result=mvc.perform(post("/api/programs").with(user(actor)).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body)))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asLong();
    }
    int count(){return s.database().queryForObject("SELECT COUNT(*) FROM programs",Integer.class);}

    @Test void administratorCreatesAllFieldsAndOfferings() throws Exception {
        long id=save("admin",valid());
        var row=s.database().queryForMap("SELECT * FROM programs WHERE id=?",id);
        for(String key:List.of("name","level","college","description","requirements","questions","other_requirements","contact"))assertEquals(valid().get(key),row.get(key),key);
        assertEquals("90.50",row.get("fee").toString());assertEquals(valid().get("deadline"),row.get("deadline").toString());
        assertEquals(2,programs.offerings(id).size());
        mvc.perform(get("/api/programs").with(user("admin"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].other_requirements").value(valid().get("other_requirements")))
                .andExpect(jsonPath("$[0].offerings.length()").value(2)).andExpect(jsonPath("$[0].can_edit").value(true));
    }
    @Test void legacySingleOfferingRemainsCompatible() throws Exception {
        var body=valid();body.remove("offerings");body.put("campus","Distance");body.put("term","Fall 2030");body.remove("other_requirements");
        long id=save("admin",body);assertEquals(List.of(new ProgramService.Offering("Distance","Fall 2030")),programs.offerings(id));
        assertEquals("",s.database().queryForObject("SELECT other_requirements FROM programs WHERE id=?",String.class,id));
    }
    @ParameterizedTest @ValueSource(strings={"APPLICANT","REVIEWER","IT","REFERENCE","ADVISOR"})
    void roleAloneDoesNotPermitCreation(String role) throws Exception {
        account("outsider",role);
        mvc.perform(post("/api/programs").with(user("outsider")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(valid())))
                .andExpect(status().isForbidden());assertEquals(0,count());
        mvc.perform(get("/api/program-access").with(user("outsider"))).andExpect(jsonPath("$.can_create").value(false));
    }
    @Test void advisorCanCreateOnlyInDelegatedCollegeAndEditAssignedPrograms() throws Exception {
        account("advisor","ADVISOR");
        programs.setAccess(accountId("advisor"),new ProgramService.AccessInput(List.of("Engineering"),List.of()));
        long id=save("advisor",valid());assertTrue(programs.canEdit(s.account("advisor"),id));
        var wrong=valid();wrong.put("college","Science");
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(wrong))).andExpect(status().isForbidden());
        long other=save("admin",valid());var edit=valid();edit.put("id",other);
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(edit))).andExpect(status().isForbidden());
        edit.put("id",id);edit.put("name","Advisor revised name");save("advisor",edit);
        edit.put("college","Science");
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(edit))).andExpect(status().isForbidden());
    }
    @Test void onlyAdminCanGrantAndRevocationTakesEffectImmediately() throws Exception {
        account("advisor","ADVISOR");account("student","APPLICANT");long id=accountId("advisor");
        String grant="{\"colleges\":[\"Engineering\"],\"program_ids\":[]}";
        mvc.perform(post("/api/users/"+id+"/program-access").with(user("student")).with(csrf()).contentType("application/json").content(grant)).andExpect(status().isForbidden());
        mvc.perform(post("/api/users/"+id+"/program-access").with(user("admin")).with(csrf()).contentType("application/json").content(grant)).andExpect(status().isOk());
        long program=save("advisor",valid());
        mvc.perform(post("/api/users/"+id+"/program-access").with(user("admin")).with(csrf()).contentType("application/json").content("{\"colleges\":[],\"program_ids\":[]}")).andExpect(status().isOk());
        var body=valid();body.put("id",program);
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isForbidden());
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(valid()))).andExpect(status().isForbidden());
    }
    @Test void invalidGrantPreservesPreviousPermissions() throws Exception {
        account("advisor","ADVISOR");long id=accountId("advisor");
        programs.setAccess(id,new ProgramService.AccessInput(List.of("Engineering"),List.of()));
        mvc.perform(post("/api/users/"+id+"/program-access").with(user("admin")).with(csrf()).contentType("application/json").content("{\"colleges\":[\"Science\"],\"program_ids\":[999999]}")).andExpect(status().isBadRequest());
        assertEquals(List.of("Engineering"),programs.colleges(id));
    }
    @Test void demotingAdvisorClearsDelegatedPermissions() throws Exception {
        account("advisor","ADVISOR");long id=accountId("advisor");
        programs.setAccess(id,new ProgramService.AccessInput(List.of("Engineering"),List.of()));
        save("advisor",valid());
        String update="{\"role\":\"APPLICANT\",\"approved\":\"true\",\"first_name\":\"Test\",\"last_name\":\"Person\",\"email\":\"advisor@example.test\",\"phone\":\"202-555-0100\"}";
        mvc.perform(post("/api/users/"+id).with(user("admin")).with(csrf()).contentType("application/json").content(update)).andExpect(status().isOk());
        assertTrue(programs.colleges(id).isEmpty());assertTrue(programs.assignments(id).isEmpty());
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(valid()))).andExpect(status().isForbidden());
    }
    @Test void disabledAdvisorAndMissingCsrfAreDenied() throws Exception {
        account("advisor","ADVISOR");programs.setAccess(accountId("advisor"),new ProgramService.AccessInput(List.of("Engineering"),List.of()));
        s.database().update("UPDATE accounts SET approved=FALSE WHERE username='advisor'");
        mvc.perform(post("/api/programs").with(user("advisor")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(valid()))).andExpect(status().isForbidden());
        mvc.perform(post("/api/programs").with(user("admin")).contentType("application/json").content(json.writeValueAsBytes(valid()))).andExpect(status().isForbidden());
        mvc.perform(get("/api/programs")).andExpect(status().isUnauthorized());assertEquals(0,count());
    }
    static Stream<Arguments> invalidFields() {
        return Stream.of(Arguments.of("name"," "),Arguments.of("name","n".repeat(201)),Arguments.of("description",null),
            Arguments.of("requirements",""),Arguments.of("college","c".repeat(201)),Arguments.of("contact",""),
            Arguments.of("level","Bachelors"),Arguments.of("deadline","2027-02-30"),Arguments.of("deadline",""),
            Arguments.of("fee",null),Arguments.of("fee","-0.01"),Arguments.of("fee","90.125"),Arguments.of("fee","100000000.00"),
            Arguments.of("fee","not money"),Arguments.of("questions","q".repeat(4001)),Arguments.of("other_requirements","x".repeat(4001)),
            Arguments.of("offerings",List.of()),Arguments.of("offerings",Collections.singletonList(null)),
            Arguments.of("offerings",List.of(Map.of("campus","Mars","term","Fall 2030"))),
            Arguments.of("offerings",List.of(Map.of("campus","Main","term"," "))),
            Arguments.of("offerings",List.of(Map.of("campus","Main","term","t".repeat(81)))),
            Arguments.of("offerings",List.of(Map.of("campus","Main","term","Fall 2030"),Map.of("campus","Main","term","Fall 2030"))),
            Arguments.of("offerings",Collections.nCopies(25,Map.of("campus","Main","term","Fall 2030"))));
    }
    @ParameterizedTest(name="invalid {0} [{index}]") @MethodSource("invalidFields")
    void invalidProgramDoesNotWriteAnyRecords(String field,Object value) throws Exception {
        var body=valid();body.put(field,value);
        mvc.perform(post("/api/programs").with(user("admin")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isBadRequest());
        assertEquals(0,count());assertEquals(0,s.database().queryForObject("SELECT COUNT(*) FROM program_offerings",Integer.class));
    }
    @Test void zeroFeeOptionalFieldsAndHistoricalDeadlineAreAllowed() throws Exception {
        var body=valid();body.put("fee","0.00");body.put("questions","");body.put("other_requirements",null);body.put("deadline","2020-01-01");
        long id=save("admin",body);account("student","APPLICANT");
        mvc.perform(post("/api/applications").with(user("student")).with(csrf()).contentType("application/json").content("{\"program_id\":\""+id+"\",\"campus\":\"Main\",\"term\":\"Fall 2030\"}")).andExpect(status().isBadRequest());
    }
    @Test void applicationMustSelectAnOfferedPair() throws Exception {
        long id=save("admin",valid());account("student","APPLICANT");
        for(String extra:List.of("",",\"campus\":\"Online\",\"term\":\"Fall 2030\""))
            mvc.perform(post("/api/applications").with(user("student")).with(csrf()).contentType("application/json").content("{\"program_id\":\""+id+"\""+extra+"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/applications").with(user("student")).with(csrf()).contentType("application/json").content("{\"program_id\":\""+id+"\",\"campus\":\"Online\",\"term\":\"Spring 2031\"}")).andExpect(status().isOk());
        assertEquals("Online",s.database().queryForObject("SELECT campus FROM applications",String.class));
        assertEquals("Spring 2031",s.database().queryForObject("SELECT term FROM applications",String.class));
    }
    @Test void editingCannotRemoveAnOfferingUsedByAnApplication() throws Exception {
        var body=valid();long id=save("admin",body);account("student","APPLICANT");
        s.database().update("INSERT INTO applications(account_id,program_id,campus,term) VALUES(?,?,?,?)",accountId("student"),id,"Main","Fall 2030");
        body.put("id",id);body.put("name","Safe update");save("admin",body);
        body.put("name","Must not be stored");body.put("offerings",List.of(Map.of("campus","Online","term","Spring 2031")));
        mvc.perform(post("/api/programs").with(user("admin")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isBadRequest());
        assertEquals("Safe update",s.database().queryForObject("SELECT name FROM programs WHERE id=?",String.class,id));assertEquals(2,programs.offerings(id).size());
    }
}
