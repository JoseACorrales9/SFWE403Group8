package edu.arizona.gdas;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class Errors {
  @ExceptionHandler(ApplicationService.ValidationFailure.class)
  ResponseEntity<?> validation(ApplicationService.ValidationFailure e) {
    return ResponseEntity.unprocessableEntity()
        .body(Map.of("message", e.getMessage(), "errors", e.errors()));
  }

  @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
  ResponseEntity<?> upload(Exception e) {
    return ResponseEntity.status(413)
        .body(Map.of("message", "Upload is too large. The limit is 10 MB per file."));
  }

  @ExceptionHandler({IllegalArgumentException.class, java.time.format.DateTimeParseException.class})
  ResponseEntity<?> invalid(Exception e) {
    return ResponseEntity.badRequest()
        .body(Map.of("message", "Invalid field value. Check dates and numbers."));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<?> duplicate(Exception e) {
    return ResponseEntity.badRequest()
        .body(Map.of("message", "Record conflicts with existing data or a field is too long."));
  }

  @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
  ResponseEntity<?> status(org.springframework.web.server.ResponseStatusException e) {
    return ResponseEntity.status(e.getStatusCode())
        .body(
            Map.of(
                "message",
                e.getReason() == null ? "Access denied or record unavailable." : e.getReason()));
  }
}
