package com.ankan.flashsale.common.ratelimit;

import com.ankan.flashsale.common.error.RateLimitedException;
import com.ankan.flashsale.common.ratelimit.RateLimitProperties.Limit;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Token buckets kept in Redis, so a limit holds across all app instances and not per instance. */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    private final ProxyManager<String> buckets;

    public RateLimiter(ProxyManager<String> buckets) {
        this.buckets = buckets;
    }

    /** Takes one token from the bucket, or throws {@link RateLimitedException} if it is empty. */
    public void check(String key, Limit limit) {
        ConsumptionProbe probe;
        try {
            probe = buckets.builder()
                    .build("rl:" + key, () -> configurationFor(limit))
                    .tryConsumeAndReturnRemaining(1);
        } catch (RuntimeException ex) {
            // Let the request through. A broken limiter should not lock everyone out, and stock stays safe because
            // the reserve script needs Redis too.
            log.warn("Rate limiter unavailable, allowing {}: {}", key, ex.toString());
            return;
        }
        if (!probe.isConsumed()) {
            throw new RateLimitedException(Duration.ofNanos(probe.getNanosToWaitForRefill()));
        }
    }

    private static BucketConfiguration configurationFor(Limit limit) {
        return BucketConfiguration.builder()
                .addLimit(bandwidth -> bandwidth
                        .capacity(limit.requests())
                        .refillGreedy(limit.requests(), limit.period()))
                .build();
    }
}
