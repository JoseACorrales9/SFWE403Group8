package edu.arizona.gdas;

import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ApplicantDashboardController {
    private final AdmissionsService accounts;
    private final ApplicantDashboardService dashboard;

    public ApplicantDashboardController(AdmissionsService accounts, ApplicantDashboardService dashboard) {
        this.accounts = accounts;
        this.dashboard = dashboard;
    }

    private Map<String, Object> actor(Principal principal) { return accounts.active(principal.getName()); }

    @GetMapping("/dashboard")
    List<Map<String, Object>> dashboard(Principal p) { return dashboard.dashboard(actor(p)); }

    @GetMapping("/applications/{id}/summary")
    Map<String, Object> summary(Principal p, @PathVariable long id) { return dashboard.summary(actor(p), id); }

    @GetMapping("/applications/{id}/messages")
    List<Map<String, Object>> messages(Principal p, @PathVariable long id) { return dashboard.messages(actor(p), id); }

    @GetMapping("/applications/{id}/requests")
    List<Map<String, Object>> requests(Principal p, @PathVariable long id) { return dashboard.requests(actor(p), id); }

    @PostMapping("/applications/{id}/requests")
    void request(Principal p, @PathVariable long id, @RequestBody Map<String, String> input) {
        dashboard.requestInformation(actor(p), id, input);
    }

    @PostMapping("/applications/{id}/requests/{requestId}/resolve")
    void resolve(Principal p, @PathVariable long id, @PathVariable long requestId) {
        dashboard.resolveRequest(actor(p), id, requestId);
    }
}

