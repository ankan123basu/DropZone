package com.ankan.flashsale.common.error;

import org.springframework.http.HttpStatus;

/**
 * Stable codes returned in the {@code code} field of every error response.
 *
 * <p>Clients branch on these names, so renaming one is a breaking API change. The human-readable
 * {@code detail} text can change freely.
 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    BAD_REQUEST(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    NOT_ADMITTED(HttpStatus.FORBIDDEN),
    EMAIL_TAKEN(HttpStatus.CONFLICT),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    SALE_NOT_ACTIVE(HttpStatus.CONFLICT),
    SOLD_OUT(HttpStatus.CONFLICT),
    LIMIT_REACHED(HttpStatus.CONFLICT),
    ORDER_EXPIRED(HttpStatus.CONFLICT),
    ORDER_ALREADY_PAID(HttpStatus.CONFLICT),
    ORDER_NOT_PAYABLE(HttpStatus.CONFLICT),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    /** Temporary failure. Retrying with the same Idempotency-Key is safe. */
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
