package com.ankan.flashsale.common.error;

import com.ankan.flashsale.common.web.CorrelationIdFilter;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception into an RFC 7807 Problem Details response carrying a stable {@code code} and the
 * {@code requestId} that identifies the request in the logs.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public record FieldViolation(String field, String message) {
    }

    @ExceptionHandler(ApiException.class)
    ProblemDetail handleApiException(ApiException ex) {
        return problem(ex.code(), ex.getMessage());
    }

    @ExceptionHandler(RateLimitedException.class)
    ResponseEntity<ProblemDetail> handleRateLimited(RateLimitedException ex) {
        return ResponseEntity.status(ex.code().status())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()))
                .body(problem(ex.code(), ex.getMessage()));
    }

    /** The token is missing, malformed, expired or has a bad signature. The reason is not disclosed. */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleUnauthenticated() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(ErrorCode.UNAUTHENTICATED, "Log in to continue."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleForbidden() {
        return problem(ErrorCode.FORBIDDEN, "You do not have permission to do this.");
    }

    /** Redis or Postgres is unreachable or too slow. */
    @ExceptionHandler({DataAccessResourceFailureException.class, QueryTimeoutException.class})
    ProblemDetail handleUnavailable(Exception ex) {
        log.error("A backing service is unavailable", ex);
        return problem(ErrorCode.SERVICE_UNAVAILABLE, "The service is temporarily unavailable. Please try again.");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        // Log the cause but keep it out of the response: it can reveal SQL or class names.
        log.error("Unhandled exception", ex);
        return problem(ErrorCode.INTERNAL_ERROR, "Something went wrong. Quote the requestId when reporting this.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // Field errors come from a single field; global errors come from rules across fields, such as start before end.
        List<FieldViolation> violations = Stream.concat(
                        ex.getBindingResult().getFieldErrors().stream()
                                .map(e -> new FieldViolation(e.getField(), e.getDefaultMessage())),
                        ex.getBindingResult().getGlobalErrors().stream()
                                .map(e -> new FieldViolation(null, e.getDefaultMessage())))
                .toList();
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, "The request has invalid fields.");
        body.setProperty("errors", violations);
        return new ResponseEntity<>(body, headers, status);
    }

    /** Spring's own errors (malformed JSON, unknown path, wrong method) arrive here without our extra fields. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail detail) {
            addCommonFields(detail, codeFor(status));
        }
        return response;
    }

    private static String codeFor(HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return ErrorCode.INTERNAL_ERROR.name();
        }
        HttpStatus known = HttpStatus.resolve(status.value());
        // The HttpStatus name is already a stable code, for example METHOD_NOT_ALLOWED.
        return known == null ? ErrorCode.BAD_REQUEST.name() : known.name();
    }

    private static ProblemDetail problem(ErrorCode code, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(code.status(), detail);
        addCommonFields(body, code.name());
        return body;
    }

    private static void addCommonFields(ProblemDetail body, String code) {
        body.setProperty("code", code);
        body.setProperty("requestId", MDC.get(CorrelationIdFilter.MDC_KEY));
    }
}
