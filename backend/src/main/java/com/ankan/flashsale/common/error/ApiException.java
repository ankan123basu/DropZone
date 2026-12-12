package com.ankan.flashsale.common.error;

/** An expected failure that maps to an {@link ErrorCode}. The message is shown to the client. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;

    public ApiException(ErrorCode code, String message) {
        // No stack trace: these are normal outcomes (thousands of SOLD_OUT per second in a sale),
        // and filling in stack traces at that rate costs real CPU time.
        super(message, null, false, false);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
