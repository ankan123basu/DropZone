package com.ankan.flashsale.common.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    /**
     * Injected wherever code needs the time, so tests can control it.
     *
     * <p>Ticks in microseconds because Postgres stores no finer. Otherwise a timestamp returned right after
     * an insert would differ from the same value read back later.
     */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}
