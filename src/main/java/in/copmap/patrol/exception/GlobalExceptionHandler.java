package in.copmap.patrol.exception;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import lombok.extern.slf4j.Slf4j;


@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(PatrolNotFoundException.class)
    public ResponseEntity<ErrorResponse> handlePatrolNotFound(PatrolNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("PATROL_NOT_FOUND", ex.getMessage()));
    }

    @ExceptionHandler(OfficerAlreadyAssignedException.class)
    public ResponseEntity<ErrorResponse> handleAlreadyAssigned(OfficerAlreadyAssignedException ex) {
        // 409 Conflict — the mobile app should show "Officer already on duty"
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("OFFICER_ALREADY_ASSIGNED", ex.getMessage()));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ErrorResponse> handleSecurity(SecurityException ex) {
        // 403 — log the attempt but don't reveal details
        log.warn("Security violation: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ErrorResponse("FORBIDDEN", "You do not have permission for this action"));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException ex) {
        // 409 — business logic conflict (wrong state transition, lock contention, etc.)
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("OPERATION_NOT_ALLOWED", ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleBadArgument(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(new ErrorResponse("INVALID_REQUEST", ex.getMessage()));
    }

    /**
     * Handles @Valid failures on request bodies.
     * Returns field-level validation errors so the mobile app
     * can highlight the specific field that failed.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ValidationErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
            .collect(Collectors.toMap(
                FieldError::getField,
                fe -> fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "Invalid value",
                (existing, replacement) -> existing  // keep first error per field
            ));

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(new ValidationErrorResponse("VALIDATION_FAILED", "Request validation failed", fieldErrors));
    }

    /** Catch-all — prevents leaking internal details on unexpected errors */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex) {
        // Log the full exception internally, never send it to the client
        log.error("Unhandled exception: {}", ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(new ErrorResponse("INTERNAL_ERROR",
                "An unexpected error occurred. Please contact system support."));
    }

    // ── Response records ──────────────────────────────────────────────────────

    public record ErrorResponse(String error, String message, Instant timestamp) {
        public ErrorResponse(String error, String message) {
            this(error, message, Instant.now());
        }
    }

    public record ValidationErrorResponse(
        String error, String message,
        Map<String, String> fieldErrors,
        Instant timestamp
    ) {
        public ValidationErrorResponse(String error, String message, Map<String, String> fieldErrors) {
            this(error, message, fieldErrors, Instant.now());
        }
    }
}