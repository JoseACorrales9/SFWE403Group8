package edu.arizona.gdas;

import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/programs/{id}/requirements")
public class ProgramRequirementsController {
    private final AdmissionsService accounts;
    private final AccessControl access;
    private final ProgramRequirementsService requirements;
    public ProgramRequirementsController(AdmissionsService accounts, AccessControl access, ProgramRequirementsService requirements) {
        this.accounts = accounts; this.access = access; this.requirements = requirements;
    }
    @GetMapping
    public Map<String, Object> read(Principal p, @PathVariable long id) {
        var programs = access.programs(accounts.active(p.getName()));
        if (programs.stream().noneMatch(row -> ((Number) row.get("id")).longValue() == id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return requirements.read(id);
    }
    @PutMapping
    public Map<String, Object> update(Principal p, @PathVariable long id, @RequestBody Map<String, Object> input) {
        return requirements.update(id, accounts.active(p.getName()), input);
    }
}

