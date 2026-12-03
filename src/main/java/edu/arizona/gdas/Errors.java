package edu.arizona.gdas;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.dao.DataIntegrityViolationException;
@RestControllerAdvice
public class Errors {
 @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
 ResponseEntity<?> uploadTooLarge(Exception e){return ResponseEntity.status(413).body(Map.of("message","Upload must be 10 MB or smaller."));}
 @ExceptionHandler({IllegalArgumentException.class,java.time.format.DateTimeParseException.class})
 ResponseEntity<?> invalid(Exception e){return ResponseEntity.badRequest().body(Map.of("message","Invalid field value. Check dates and numbers."));}
 @ExceptionHandler(DataIntegrityViolationException.class)
 ResponseEntity<?> duplicate(Exception e){return ResponseEntity.badRequest().body(Map.of("message","Record conflicts with existing data or a field is too long."));}
 @ExceptionHandler(ApplicationValidationService.ValidationException.class)
 ResponseEntity<?> validation(ApplicationValidationService.ValidationException e){return ResponseEntity.badRequest().body(Map.of("message",e.getMessage(),"errors",e.fieldErrors().stream().map(ApplicationValidationService.FieldError::message).toList(),"field_errors",e.fieldErrors()));}
 @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
 ResponseEntity<?> status(org.springframework.web.server.ResponseStatusException e){return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",e.getReason()==null?"Access denied or record unavailable.":e.getReason()));}
}

