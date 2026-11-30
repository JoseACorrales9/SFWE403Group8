package edu.arizona.gdas;

import java.security.Principal;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class RoleController {
 private final AdmissionsService service;
 private final AccessControl access;
 private final WorkflowService workflow;
 public RoleController(AdmissionsService service,AccessControl access,WorkflowService workflow){this.service=service;this.access=access;this.workflow=workflow;}
 private Map<String,Object> actor(Principal principal){return service.active(principal.getName());}

 @GetMapping("/assignments") Map<String,Object> assignments(Principal p){return access.assignments(actor(p));}
 @PostMapping("/assignments") void assign(Principal p,@RequestBody Map<String,String> input){access.assign(actor(p),input);}
 @GetMapping("/support/accounts") List<Map<String,Object>> support(Principal p){return access.supportAccounts(actor(p));}
 @PostMapping("/support/accounts/{id}/unlock") void unlock(Principal p,@PathVariable long id){access.unlock(actor(p),id);}
 @PostMapping("/reference/letters") void submit(Principal p,@RequestBody Map<String,String> input){access.submitLetter(actor(p),input);}
 @GetMapping("/applications/{id}/letters") List<Map<String,Object>> letters(Principal p,@PathVariable long id){return access.letters(actor(p),id);}
 @GetMapping("/applications/{id}/letters/{letterId}/download")
 ResponseEntity<byte[]> downloadLetter(Principal p,@PathVariable long id,@PathVariable long letterId){
  Map<String,Object> file=access.letterFile(actor(p),id,letterId);
  String filename=Objects.toString(file.get("file_name"),"recommendation-letter").replaceAll("[\\r\\n\"]","_").replace("\\","_");
  MediaType contentType=MediaType.parseMediaType(Objects.toString(file.get("content_type"),"application/octet-stream"));
  return ResponseEntity.ok().contentType(contentType)
   .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"" + filename + "\"")
   .body((byte[])file.get("file_data"));
 }
 @PostMapping(value="/reference/letters/upload",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 void submitLetterUpload(Principal p,@RequestParam("file") MultipartFile file){access.submitLetterUpload(actor(p),file);}
 @PostMapping("/me") void profile(Principal p,@RequestBody Map<String,String> input){workflow.profile(actor(p),input);}
 @GetMapping("/applications/{id}/reviews") List<Map<String,Object>> reviews(Principal p,@PathVariable long id){return workflow.reviews(actor(p),id);}
 @PostMapping("/applications/{id}/reviews") void review(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.review(actor(p),id,input);}
 @PostMapping("/applications/{id}/messages") void message(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.communicate(actor(p),id,input);}
 @PostMapping("/applications/{id}/status") void status(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.status(actor(p),id,input);}
 @PostMapping("/applications/{id}/decision") void decision(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.decision(actor(p),id,input);}
 @GetMapping("/reports") List<Map<String,Object>> reports(Principal p){return workflow.reports(actor(p));}
 @GetMapping("/reports/applications") List<Map<String,Object>> applicationReport(Principal p,@RequestParam Map<String,String> filters){
  return workflow.applicationReport(actor(p),filters);
 }
 @GetMapping(value="/reports/applications.csv",produces="text/csv")
 ResponseEntity<byte[]> applicationReportCsv(Principal p,@RequestParam Map<String,String> filters){
  byte[] csv=workflow.applicationReportCsv(actor(p),filters).getBytes(StandardCharsets.UTF_8);
  return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
   .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"ua-gdas-application-report.csv\"").body(csv);
 }
}

