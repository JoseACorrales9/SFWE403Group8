package edu.arizona.gdas;

import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class RecommendationInvitationController {
    private final AdmissionsService accounts;
    private final RecommendationInvitationService invitations;
    public RecommendationInvitationController(AdmissionsService accounts, RecommendationInvitationService invitations) {
        this.accounts = accounts; this.invitations = invitations;
    }
    @PostMapping("/applications/{id}/invitations")
    Map<String,Object> issue(Principal p, @PathVariable long id, @RequestBody Map<String,String> input) {
        return invitations.issue(accounts.active(p.getName()), id, input);
    }
    @GetMapping("/applications/{id}/invitations")
    List<Map<String,Object>> list(Principal p, @PathVariable long id) { return invitations.list(accounts.active(p.getName()), id); }
    @PostMapping("/applications/{id}/invitations/{invitationId}/resend")
    Map<String,Object> resend(Principal p, @PathVariable long id, @PathVariable long invitationId, @RequestBody Map<String,String> input) {
        return invitations.resend(accounts.active(p.getName()), id, invitationId, input);
    }
    @GetMapping("/reference/invitation")
    Map<String,Object> own(Principal p) { return invitations.ownInvitation(accounts.active(p.getName())); }
}

