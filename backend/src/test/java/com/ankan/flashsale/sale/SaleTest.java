package com.ankan.flashsale.sale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SaleTest {

    @Test
    void isOpenFromTheStartUpToButNotIncludingTheEnd() {
        Instant start = Instant.parse("2026-12-24T10:00:00Z");
        Instant end = start.plusSeconds(600);
        Sale sale = new Sale(null, 10, 1, start, end, start);

        assertThat(sale.isOpenAt(start.minusMillis(1))).isFalse();
        assertThat(sale.isOpenAt(start)).isTrue();
        assertThat(sale.isOpenAt(end.minusMillis(1))).isTrue();
        assertThat(sale.isOpenAt(end)).isFalse();
    }
}
