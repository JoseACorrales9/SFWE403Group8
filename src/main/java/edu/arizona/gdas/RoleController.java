package edu.arizona.gdas;

import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;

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
 @PostMapping("/me") void profile(Principal p,@RequestBody Map<String,String> input){workflow.profile(actor(p),input);}
 @GetMapping("/applications/{id}/reviews") List<Map<String,Object>> reviews(Principal p,@PathVariable long id){return workflow.reviews(actor(p),id);}
 @PostMapping("/applications/{id}/reviews") void review(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.review(actor(p),id,input);}
 @PostMapping("/applications/{id}/messages") void message(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.communicate(actor(p),id,input);}
 @PostMapping("/applications/{id}/status") void status(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.status(actor(p),id,input);}
 @PostMapping("/applications/{id}/decision") void decision(Principal p,@PathVariable long id,@RequestBody Map<String,String> input){workflow.decision(actor(p),id,input);}
 @GetMapping("/reports") List<Map<String,Object>> reports(Principal p){return workflow.reports(actor(p));}
}
