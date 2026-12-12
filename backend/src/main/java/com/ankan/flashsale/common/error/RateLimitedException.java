package com.ankan.flashsale.common.error;

import java.time.Duration;

public class RateLimitedException extends ApiException {

    private final long retryAfterSeconds;

    public RateLimitedException(Duration wait) {
        super(ErrorCode.RATE_LIMITED, "Too many requests. Please slow down.");
        // Round up: a client that waits 0 seconds would be rejected again straight away.
        this.retryAfterSeconds = Math.max(1, wait.plusMillis(999).toSeconds());
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
