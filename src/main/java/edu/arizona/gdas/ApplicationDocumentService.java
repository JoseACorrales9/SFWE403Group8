package edu.arizona.gdas;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static edu.arizona.gdas.AdmissionsService.bad;

@Service
public class ApplicationDocumentService {
    private final JdbcTemplate db;
    private final AccessControl access;
    public ApplicationDocumentService(JdbcTemplate db, AccessControl access) { this.db = db; this.access = access; }
    private static final String METADATA = "SELECT id,application_id,document_type,file_name,content_type,file_size,uploaded_by,created_at FROM application_documents ";

    public List<Map<String, Object>> list(long applicationId, Map<String, Object> actor) {
        access.application(applicationId, actor);
        return db.queryForList(METADATA + "WHERE application_id=? ORDER BY id", applicationId);
    }

    public Map<String, Object> download(long applicationId, long documentId, Map<String, Object> actor) {
        access.application(applicationId, actor);
        var rows = db.query("SELECT file_name,content_type,file_data FROM application_documents WHERE application_id=? AND id=?",
            (rs, n) -> Map.<String, Object>of("file_name", rs.getString(1), "content_type", rs.getString(2), "file_data", rs.getBytes(3)), applicationId, documentId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    private void writable(long id, Map<String, Object> actor) {
        var application = access.editApplication(id, actor); // Serializes with submission and decision writes.
        if (!"UNDECIDED".equals(application.get("decision"))) throw bad("Application has a final decision.");
    }

    @Transactional
    public Map<String, Object> upload(long id, Map<String, Object> actor, String type, MultipartFile file, Long replaceId) {
        writable(id, actor);
        if (!ProgramRequirementsService.DOCUMENT_TYPES.contains(type)) throw bad("Unsupported supporting-document type.");
        if (file == null || file.isEmpty() || file.getSize() > 10L * 1024 * 1024) throw bad("Choose a PDF or Word document of at most 10 MB.");
        String name = Objects.toString(file.getOriginalFilename(), "").replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (name.isBlank() || name.length() > 200) throw bad("Invalid document filename.");
        String lower = name.toLowerCase(Locale.ROOT);
        String mime = lower.endsWith(".pdf") ? "application/pdf" : lower.endsWith(".doc") ? "application/msword" : lower.endsWith(".docx") ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document" : "";
        if (mime.isEmpty() || (file.getContentType() != null && !file.getContentType().isBlank() && !file.getContentType().equals("application/octet-stream") && !mime.equals(file.getContentType()))) throw bad("The document extension and content type must match PDF or Word.");
        byte[] bytes;
        try { bytes = file.getBytes(); } catch (IOException e) { throw bad("Document could not be read."); }
        if (!validSignature(lower, bytes)) throw bad("The document content does not match its extension.");
        if (replaceId != null) removeRow(id, replaceId);
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        String safeName = name;
        db.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO application_documents(application_id,document_type,file_name,content_type,file_size,file_data,uploaded_by) VALUES(?,?,?,?,?,?,?)", new String[]{"id"});
            statement.setLong(1, id); statement.setString(2, type); statement.setString(3, safeName); statement.setString(4, mime);
            statement.setLong(5, bytes.length); statement.setBytes(6, bytes); statement.setLong(7, ((Number) actor.get("id")).longValue());
            return statement;
        }, key);
        touch(id);
        return db.queryForMap(METADATA + "WHERE id=?", Objects.requireNonNull(key.getKey()).longValue());
    }

    private boolean validSignature(String name, byte[] bytes) {
        if (name.endsWith(".pdf")) return bytes.length >= 5 && new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-");
        if (name.endsWith(".doc")) return bytes.length >= 8 && Arrays.equals(Arrays.copyOf(bytes, 8), new byte[]{(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1});
        boolean contentTypes = false, document = false;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            int entries = 0; long total = 0; byte[] buffer = new byte[8192];
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (++entries > 2000) return false;
                int count;
                while ((count = zip.read(buffer)) != -1) { total += count; if (total > 20L * 1024 * 1024) return false; }
                contentTypes |= "[Content_Types].xml".equals(entry.getName());
                document |= "word/document.xml".equals(entry.getName());
            }
        } catch (IOException e) { return false; }
        return contentTypes && document;
    }

    @Transactional
    public void delete(long id, long documentId, Map<String, Object> actor) {
        writable(id, actor); removeRow(id, documentId); touch(id);
    }
    private void removeRow(long id, long documentId) {
        db.update("DELETE FROM education_transcripts WHERE application_id=? AND document_id=?",id,documentId);
        if (db.update("DELETE FROM application_documents WHERE id=? AND application_id=?", documentId, id) != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    private void touch(long id) { db.update("UPDATE applications SET updated_at=CURRENT_TIMESTAMP WHERE id=?", id); }
}

