package com.ankan.flashsale.common.ratelimit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dropzone.rate-limit")
public record RateLimitProperties(Limit authPerIp, Limit purchasePerIp, Limit purchasePerUser) {

    /** At most {@code requests} in a burst, refilled evenly over {@code period}. */
    public record Limit(int requests, Duration period) {
    }
}
