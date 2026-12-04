package edu.arizona.gdas;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ScholarshipController {
    private final AdmissionsService accounts;
    private final ScholarshipService scholarships;
    private final ScholarshipCommunicationService communications;
    private final ScholarshipPanelService panels;
    private final ScholarshipDisbursementService disbursements;

    public ScholarshipController(
        AdmissionsService accounts,
        ScholarshipService scholarships,
        ScholarshipCommunicationService communications,
        ScholarshipPanelService panels,
        ScholarshipDisbursementService disbursements
    ) {
        this.accounts = accounts;
        this.scholarships = scholarships;
        this.communications = communications;
        this.panels = panels;
        this.disbursements = disbursements;
    }

    private Map<String, Object> actor(Principal p) {
        return accounts.active(p.getName());
    }

    @GetMapping("/scholarships")
    List<Map<String, Object>> search(Principal p, @RequestParam Map<String, String> filters) {
        return scholarships.search(actor(p), filters);
    }

    @GetMapping("/scholarships/years")
    List<Map<String, Object>> years(Principal p) {
        return scholarships.annualSummary(actor(p));
    }

    @GetMapping("/scholarships/my-applications")
    List<Map<String, Object>> myApplications(Principal p) {
        return scholarships.myApplications(actor(p));
    }

    @GetMapping("/scholarships/panel-candidates")
    List<Map<String, Object>> panelCandidates(Principal p) {
        return panels.candidates(actor(p));
    }

    @GetMapping("/scholarships/disbursement-report")
    Map<String, Object> disbursementReport(Principal p, @RequestParam Map<String, String> filters) {
        return disbursements.report(actor(p), filters);
    }

    @GetMapping(value = "/scholarships/disbursement-report.csv", produces = "text/csv")
    ResponseEntity<byte[]> disbursementReportCsv(Principal p, @RequestParam Map<String, String> filters) {
        byte[] csv = disbursements.reportCsv(actor(p), filters).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ua-gdas-scholarship-disbursement-report.csv\"")
            .body(csv);
    }

    @GetMapping("/scholarships/{id}")
    Map<String, Object> get(Principal p, @PathVariable long id) {
        return scholarships.get(actor(p), id);
    }

    @PostMapping("/scholarships")
    Map<String, Object> create(Principal p, @RequestBody Map<String, Object> input) {
        return scholarships.create(actor(p), input);
    }

    @PutMapping("/scholarships/{id}")
    Map<String, Object> update(Principal p, @PathVariable long id, @RequestBody Map<String, Object> input) {
        return scholarships.update(actor(p), id, input);
    }

    @GetMapping("/scholarships/{id}/form")
    Map<String, Object> readForm(Principal p, @PathVariable long id) {
        return scholarships.readForm(actor(p), id);
    }

    @PutMapping("/scholarships/{id}/form")
    Map<String, Object> updateForm(Principal p, @PathVariable long id, @RequestBody Map<String, Object> input) {
        return scholarships.updateForm(actor(p), id, input);
    }

    @PostMapping("/scholarships/{id}/apply")
    Map<String, Object> apply(Principal p, @PathVariable long id) {
        return scholarships.apply(actor(p), id);
    }

    @GetMapping("/scholarships/{id}/applications")
    List<Map<String, Object>> applications(Principal p, @PathVariable long id) {
        return scholarships.scholarshipApplications(actor(p), id);
    }

    @GetMapping("/scholarship-applications/{appId}")
    Map<String, Object> application(Principal p, @PathVariable long appId) {
        return scholarships.getApplication(actor(p), appId);
    }

    @PostMapping("/scholarship-applications/{appId}")
    void saveApplication(Principal p, @PathVariable long appId, @RequestBody Map<String, Object> input) {
        scholarships.saveApplication(actor(p), appId, input);
    }

    @PostMapping("/scholarship-applications/{appId}/submit")
    Map<String, Object> submitApplication(
        Principal p,
        @PathVariable long appId,
        @RequestBody(required = false) Map<String, Object> input
    ) {
        return scholarships.submitApplication(actor(p), appId, input);
    }

    @PostMapping("/scholarship-applications/{appId}/decision")
    Map<String, Object> decideApplication(
        Principal p,
        @PathVariable long appId,
        @RequestBody Map<String, String> input
    ) {
        return scholarships.decideApplication(actor(p), appId, input);
    }

    @GetMapping("/scholarships/{id}/panel")
    Map<String, Object> panel(Principal p, @PathVariable long id) {
        return panels.getPanel(actor(p), id);
    }

    @PostMapping("/scholarships/{id}/panel")
    Map<String, Object> assignPanelMember(
        Principal p,
        @PathVariable long id,
        @RequestBody Map<String, String> input
    ) {
        return panels.assignMember(actor(p), id, input);
    }

    @DeleteMapping("/scholarships/{id}/panel/{accountId}")
    void removePanelMember(Principal p, @PathVariable long id, @PathVariable long accountId) {
        panels.removeMember(actor(p), id, accountId);
    }

    @GetMapping("/scholarship-applications/{appId}/panel-reviews")
    Map<String, Object> panelReviews(Principal p, @PathVariable long appId) {
        return panels.getPanelReviews(actor(p), appId);
    }

    @PostMapping("/scholarship-applications/{appId}/panel-reviews")
    Map<String, Object> submitPanelReview(
        Principal p,
        @PathVariable long appId,
        @RequestBody Map<String, Object> input
    ) {
        return panels.submitPanelReview(actor(p), appId, input);
    }

    @PostMapping("/scholarships/{id}/final-selection")
    Map<String, Object> finalSelection(
        Principal p,
        @PathVariable long id,
        @RequestBody Map<String, Object> input
    ) {
        return panels.finalSelection(actor(p), id, input);
    }

    @PostMapping("/scholarship-applications/{appId}/disbursement")
    Map<String, Object> updateDisbursement(
        Principal p,
        @PathVariable long appId,
        @RequestBody Map<String, String> input
    ) {
        return disbursements.updateDisbursement(actor(p), appId, input);
    }

    @GetMapping("/scholarships/{id}/disbursement-report")
    Map<String, Object> scholarshipDisbursementReport(
        Principal p,
        @PathVariable long id,
        @RequestParam Map<String, String> filters
    ) {
        return disbursements.reportForScholarship(actor(p), id, filters);
    }

    @GetMapping(value = "/scholarships/{id}/disbursement-report.csv", produces = "text/csv")
    ResponseEntity<byte[]> scholarshipDisbursementReportCsv(
        Principal p,
        @PathVariable long id,
        @RequestParam Map<String, String> filters
    ) {
        byte[] csv = disbursements.reportCsvForScholarship(actor(p), id, filters).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ua-gdas-scholarship-" + id + "-disbursement-report.csv\"")
            .body(csv);
    }

    @GetMapping("/scholarships/prospective-sponsors")
    List<Map<String, Object>> prospectiveSponsors(Principal p) {
        return communications.listProspectiveSponsors(actor(p));
    }

    @PostMapping("/scholarships/prospective-sponsors")
    Map<String, Object> addProspectiveSponsor(Principal p, @RequestBody Map<String, String> input) {
        return communications.addProspectiveSponsor(actor(p), input);
    }

    @DeleteMapping("/scholarships/prospective-sponsors/{id}")
    void deleteProspectiveSponsor(Principal p, @PathVariable long id) {
        communications.deleteProspectiveSponsor(actor(p), id);
    }

    @GetMapping("/scholarships/communications")
    List<Map<String, Object>> communications(Principal p, @RequestParam Map<String, String> filters) {
        return communications.listCommunications(actor(p), filters);
    }

    @PostMapping("/scholarships/communications/cycle-dates")
    Map<String, Object> cycleDates(Principal p, @RequestBody Map<String, String> input) {
        return communications.sendCycleDates(actor(p), input);
    }

    @PostMapping("/scholarships/{id}/sponsor-communications")
    Map<String, Object> sponsorNotification(
        Principal p,
        @PathVariable long id,
        @RequestBody Map<String, String> input
    ) {
        return communications.sendScholarshipNotification(actor(p), id, input);
    }

    @PostMapping("/scholarships/communications/{commId}/retry")
    void retryCommunication(Principal p, @PathVariable long commId) {
        communications.retry(actor(p), commId);
    }
}
