package nz.co.fernwork.crm.shared.web;

import java.util.List;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every error leaves as RFC 9457 Problem Details with a `code` from docs/api-conventions.md.
 * VALIDATION_FAILED also carries `errors`, one message per field.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** The unique name indexes of the settings tables (V3), roles (V39) and teams (V41); a clash on one is NAME_TAKEN. */
    private static final Set<String> NAME_INDEXES = Set.of(
            "ux_lifecycle_stages_kind_name",
            "ux_lead_sources_name",
            "ux_enquiry_types_name",
            "ux_services_name",
            "ux_quote_packages_name",
            "ux_segments_name",
            "ux_roles_name",
            "ux_teams_name");

    /** Unique email per tenant (V1); a clash written at the same time as the check is DUPLICATE_EMAIL. */
    private static final String CUSTOMER_EMAIL_INDEX = "ux_customers_email";

    /** One field message of VALIDATION_FAILED. */
    public record FieldMessage(String field, String message) {}

    @ExceptionHandler(CrmException.class)
    ResponseEntity<ProblemDetail> handleCrm(CrmException ex) {
        return problem(ex.code());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleConcurrency(ObjectOptimisticLockingFailureException ex) {
        return problem(ErrorCode.CONCURRENCY_CONFLICT);
    }

    /**
     * PostgreSQL ended the transaction as the loser of a deadlock or a lock wait, e.g. a member deactivated while a
     * record is given to them (docs/architecture.md, lock order). Nothing was written; trying again works.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleLockFailure(PessimisticLockingFailureException ex) {
        return problem(ErrorCode.CONCURRENCY_CONFLICT);
    }

    /** A role check that failed inside a controller or service. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
        return problem(ErrorCode.FORBIDDEN);
    }

    /**
     * A database constraint refused the change. The message of the database holds the values, which
     * can be personal information, so only the constraint name is logged.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex) {
        String constraint = ex.getCause() instanceof ConstraintViolationException violation
                ? String.valueOf(violation.getConstraintName())
                : "unknown";
        log.warn("Database constraint refused a change: {}", constraint);
        if (NAME_INDEXES.contains(constraint)) {
            return problem(ErrorCode.NAME_TAKEN);
        }
        if (CUSTOMER_EMAIL_INDEX.equals(constraint)) {
            return problem(ErrorCode.DUPLICATE_EMAIL);
        }
        return problem(ErrorCode.CONFLICT);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return problem(ErrorCode.INTERNAL_ERROR);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldMessage> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldMessage(error.getField(), String.valueOf(error.getDefaultMessage())))
                .toList();
        ProblemDetail body = body(ErrorCode.VALIDATION_FAILED);
        body.setProperty("errors", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldMessage> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldMessage(
                                String.valueOf(result.getMethodParameter().getParameterName()),
                                String.valueOf(error.getDefaultMessage()))))
                .toList();
        ProblemDetail body = body(ErrorCode.VALIDATION_FAILED);
        body.setProperty("errors", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /** The multipart limit of application.yml; the same answer as UploadedFile gives for a big file. */
    @Override
    protected @Nullable ResponseEntity<Object> handleMaxUploadSizeExceededException(
            org.springframework.web.multipart.MaxUploadSizeExceededException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return ResponseEntity.status(ErrorCode.FILE_TOO_LARGE.status()).body(body(ErrorCode.FILE_TOO_LARGE));
    }

    /** Spring's own errors (unreadable body, unknown path, wrong method...) get a code too. */
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ErrorCode code = codeFor(statusCode);
        ProblemDetail problem = body(code);
        problem.setStatus(statusCode.value());
        return ResponseEntity.status(statusCode).headers(headers).body(problem);
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        if (status.value() == HttpStatus.NOT_FOUND.value()) {
            return ErrorCode.NOT_FOUND;
        }
        if (status.is5xxServerError()) {
            return ErrorCode.INTERNAL_ERROR;
        }
        return ErrorCode.VALIDATION_FAILED;
    }

    private static ResponseEntity<ProblemDetail> problem(ErrorCode code) {
        return ResponseEntity.status(code.status()).body(body(code));
    }

    private static ProblemDetail body(ErrorCode code) {
        ProblemDetail problem = ProblemDetail.forStatus(code.status());
        problem.setProperty("code", code.name());
        return problem;
    }
}
