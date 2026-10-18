package edu.arizona.gdas;

import static edu.arizona.gdas.AdmissionsService.bad;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FilesService {
  public record Upload(String name, String mediaType, byte[] bytes) {}

  /** Check filename and binary format, cap ZIP expansion, and always download as an attachment. */
  public Upload validate(MultipartFile file) throws IOException {
    if (file == null || file.isEmpty() || file.getSize() > 10 * 1024 * 1024) {
      throw bad("Choose a nonempty PDF, DOC, or DOCX file of at most 10 MB.");
    }
    String name = Optional.ofNullable(file.getOriginalFilename()).orElse("document");
    name = name.replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "");
    if (name.length() > 180) name = name.substring(name.length() - 180);
    byte[] bytes = file.getBytes();
    String lower = name.toLowerCase(Locale.ROOT);
    if (lower.endsWith(".pdf")
        && new String(bytes, 0, Math.min(5, bytes.length), StandardCharsets.US_ASCII)
            .equals("%PDF-")) {
      return new Upload(name, "application/pdf", bytes);
    }
    byte[] ole = {
      (byte) 0xd0, (byte) 0xcf, 0x11, (byte) 0xe0, (byte) 0xa1, (byte) 0xb1, 0x1a, (byte) 0xe1
    };
    if (lower.endsWith(".doc")
        && bytes.length >= 8
        && Arrays.equals(ole, Arrays.copyOf(bytes, 8))) {
      return new Upload(name, "application/msword", bytes);
    }
    if (lower.endsWith(".docx")) {
      boolean contentTypes = false, document = false;
      long expanded = 0;
      int count = 0;
      try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
        java.util.zip.ZipEntry entry;
        byte[] buffer = new byte[8192];
        while ((entry = zip.getNextEntry()) != null) {
          if (++count > 2000) throw bad("DOCX contains too many archive entries.");
          if (entry.getName().equals("[Content_Types].xml")) contentTypes = true;
          if (entry.getName().equals("word/document.xml")) document = true;
          int read;
          while ((read = zip.read(buffer)) != -1) {
            expanded += read;
            if (expanded > 40 * 1024 * 1024) throw bad("DOCX expanded content is too large.");
          }
        }
      } catch (java.util.zip.ZipException invalid) {
        throw bad("Invalid DOCX archive.");
      }
      if (contentTypes && document)
        return new Upload(
            name, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", bytes);
    }
    throw bad("File contents do not match a supported PDF, DOC, or DOCX format.");
  }
}
