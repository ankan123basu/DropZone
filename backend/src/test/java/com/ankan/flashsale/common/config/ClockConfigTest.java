package com.ankan.flashsale.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import org.junit.jupiter.api.Test;

class ClockConfigTest {

    private final Clock clock = new ClockConfig().clock();

    @Test
    void isAsPreciseAsPostgres() {
        assertThat(clock.instant().getNano() % 1_000).isZero();
    }

    @Test
    void millisWorks() {
        assertThat(clock.millis()).isCloseTo(System.currentTimeMillis(), within(1_000L));
    }
}
