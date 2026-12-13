package com.ankan.flashsale.common.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
        return new MicrosecondClock(Clock.systemUTC());
    }

    /** {@code Clock.tick} would do the same, but in Java 21 its {@code millis()} fails for ticks under a millisecond. */
    private static final class MicrosecondClock extends Clock {

        private final Clock source;

        MicrosecondClock(Clock source) {
            this.source = source;
        }

        @Override
        public Instant instant() {
            return source.instant().truncatedTo(ChronoUnit.MICROS);
        }

        @Override
        public ZoneId getZone() {
            return source.getZone();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MicrosecondClock(source.withZone(zone));
        }
    }
}
