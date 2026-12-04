package edu.arizona.gdas;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/applications/{id}/documents")
public class ApplicationDocumentController {
    private final AdmissionsService accounts;
    private final ApplicationDocumentService documents;

    public ApplicationDocumentController(AdmissionsService accounts, ApplicationDocumentService documents) {
        this.accounts = accounts;
        this.documents = documents;
    }

    @GetMapping
    public List<Map<String, Object>> list(Principal p, @PathVariable long id) {
        var rows = documents.list(id, accounts.active(p.getName()));

        List<Map<String, Object>> result = new ArrayList<>();

        for (var row : rows) {
            Map<String, Object> document = new LinkedHashMap<>();

            for (var entry : row.entrySet()) {
                document.put(
                        entry.getKey().toLowerCase(Locale.ROOT),
                        entry.getValue());
            }

            result.add(document);
        }

        return result;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(Principal p, @PathVariable long id, @RequestParam String document_type,
            @RequestParam MultipartFile file, @RequestParam(required = false) Long replace_id) {
        return documents.upload(id, accounts.active(p.getName()), document_type, file, replace_id);
    }

    @GetMapping("/{documentId}")
    public ResponseEntity<byte[]> download(Principal p, @PathVariable long id, @PathVariable long documentId) {
        var file = documents.download(id, documentId, accounts.active(p.getName()));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType((String) file.get("content_type")))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename((String) file.get("file_name"), StandardCharsets.UTF_8)
                                .build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store").header("X-Content-Type-Options", "nosniff")
                .body((byte[]) file.get("file_data"));
    }

    @DeleteMapping("/{documentId}")
    public void delete(Principal p, @PathVariable long id, @PathVariable long documentId) {
        documents.delete(id, documentId, accounts.active(p.getName()));
    }
}
