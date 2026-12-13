package com.ankan.flashsale.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.Parallel;
import com.ankan.flashsale.product.ProductRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class DemoDropJobTest extends AbstractIntegrationTest {

    private static final long SLOT_SECONDS = 600;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    @Autowired
    private StringRedisTemplate redis;

    // Far in the future, so that no other test's sales get in the way.
    private final Instant slot = Instant.ofEpochSecond(
            (10_000_000L + ThreadLocalRandom.current().nextLong(1_000_000)) * SLOT_SECONDS);

    @Test
    void severalWorkersCreateOneDropPerSlot() throws Exception {
        Parallel.run(5, i -> {
            job(slot.plusSeconds(i)).run();
            return null;
        });

        Sale first = dropsSince(slot).getFirst();
        assertThat(dropsSince(slot)).hasSize(1);
        assertThat(first.getStartsAt()).isEqualTo(slot.plusSeconds(60));
        assertThat(first.getEndsAt()).isEqualTo(slot.plusSeconds(SLOT_SECONDS));

        job(slot.plusSeconds(SLOT_SECONDS)).run();

        assertThat(dropsSince(slot)).hasSize(2);
        assertThat(dropsSince(slot).getLast().getStartsAt()).isEqualTo(first.getEndsAt().plusSeconds(60));
    }

    @Test
    void reusesItsProducts() {
        job(slot).run();
        // The same shoe comes back after three slots.
        job(slot.plusSeconds(3 * SLOT_SECONDS)).run();

        assertThat(dropsSince(slot)).hasSize(2)
                .extracting(sale -> sale.getProduct().getId()).containsOnly(
                        dropsSince(slot).getFirst().getProduct().getId());
    }

    private DemoDropJob job(Instant now) {
        return new DemoDropJob(products, sales, redis, Clock.fixed(now, ZoneOffset.UTC));
    }

    private List<Sale> dropsSince(Instant from) {
        return sales.findLiveAndUpcoming(from).stream()
                .filter(sale -> sale.getStartsAt().isBefore(from.plusSeconds(10 * SLOT_SECONDS))).toList();
    }
}
