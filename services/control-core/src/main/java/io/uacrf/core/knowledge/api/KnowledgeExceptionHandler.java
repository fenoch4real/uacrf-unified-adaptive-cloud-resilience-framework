package io.uacrf.core.knowledge.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Map;

@RestControllerAdvice(basePackages = "io.uacrf.core.knowledge.api")
public class KnowledgeExceptionHandler {

    @ExceptionHandler(KnowledgeDomainException.class)
    public ResponseEntity<Map<String, Object>> handleDomain(KnowledgeDomainException ex) {
        return ResponseEntity.status(ex.getStatus()).body(Map.of(
                "code", ex.getCode(),
                "message", ex.getMessage(),
                "timestamp", Instant.now().toString()
        ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> "Field '" + fe.getField() + "' " + (fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "is invalid"))
                .distinct()
                .collect(java.util.stream.Collectors.joining("; "));
        if (details.isBlank()) {
            details = "Request payload failed field validation.";
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "code", "VALIDATION_ERROR",
                "message", details,
                "timestamp", Instant.now().toString()
        ));
    }
}
