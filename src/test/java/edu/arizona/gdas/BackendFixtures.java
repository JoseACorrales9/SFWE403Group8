package edu.arizona.gdas;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

final class BackendFixtures {
    static Map<String, Object> completeApplication() {
        var fields = new LinkedHashMap<String, Object>();
        fields.putAll(Map.of("full_name", "Alice Applicant", "email", "alice@example.test", "mailing_address", "123 Main Street", "phone", "555-0100", "date_of_birth", "2000-01-01", "citizenship", "US", "country_of_birth", "US", "residence", "US", "ethnicity", "Other", "statement", "<script>alert(1)</script>"));
        fields.putAll(Map.of("military", false, "tuition", true, "international", false, "has_sponsor", false, "has_ta_ra", false, "requires_funding", false));
        fields.put("education", List.of(Map.of("degree", "BS Software Engineering", "university", "University of Arizona", "degree_type", "Bachelors", "credits", 120, "degree_start", "2022-08-01", "degree_received", "2026-05-15", "gpa", 3.8)));
        fields.put("reference_contacts", List.of(reference("one"), reference("two"), reference("three")));
        return fields;
    }
    static Map<String, Object> reference(String name) { return Map.of("name", "Dr " + name, "title", "Professor", "affiliation", "University", "email", name + "@example.test"); }
    static MockMultipartFile pdf(String name) { return new MockMultipartFile("file", name, "application/pdf", "%PDF-1.7\ncourse fixture\n%%EOF".getBytes(StandardCharsets.US_ASCII)); }
    static void supportingDocuments(MockMvc mvc, String username, long id) throws Exception {
        for (String type : List.of("TRANSCRIPT", "RESUME")) mvc.perform(multipart("/api/applications/" + id + "/documents").file(pdf(type + ".pdf")).param("document_type", type).with(user(username)).with(csrf())).andExpect(status().isOk());
    }
}

