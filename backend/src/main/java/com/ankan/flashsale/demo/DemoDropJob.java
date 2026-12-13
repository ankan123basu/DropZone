package com.ankan.flashsale.demo;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Creates a drop every ten minutes, so that a visitor of the public demo never finds it sold out for long.
 *
 * <p>Time is cut into ten-minute slots with one drop each. It opens a minute into its slot, which gives visitors a
 * countdown and time to queue, and closes when the next slot begins.
 */
@Component
@WorkerOnly
@Profile("demo")
public class DemoDropJob {

    private static final Logger log = LoggerFactory.getLogger(DemoDropJob.class);
    private static final Duration SLOT = Duration.ofMinutes(10);
    private static final Duration COUNTDOWN = Duration.ofMinutes(1);
    private static final int STOCK = 50;

    private record Shoe(String name, String description, long pricePaise) {
    }

    private static final List<Shoe> SHOES = List.of(
            new Shoe("DropZone Volt", "Demo drop. 50 pairs, one per person.", 1_299_900),
            new Shoe("DropZone Ember", "Demo drop. 50 pairs, one per person.", 1_499_900),
            new Shoe("DropZone Glacier", "Demo drop. 50 pairs, one per person.", 1_199_900));

    private final ProductRepository products;
    private final SaleRepository sales;
    private final StringRedisTemplate redis;
    private final Clock clock;

    public DemoDropJob(ProductRepository products, SaleRepository sales, StringRedisTemplate redis, Clock clock) {
        this.products = products;
        this.sales = sales;
        this.redis = redis;
        this.clock = clock;
    }

    /** Also runs at startup, so that a fresh deployment does not stay empty until the next slot. */
    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 */10 * * * *")
    public void run() {
        long slot = clock.millis() / SLOT.toMillis();
        String claim = "demo-drop:" + slot;
        // Several workers, or a restart within the slot, must not create a second drop.
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(claim, "1", SLOT.multipliedBy(2)))) {
            return;
        }
        try {
            createDrop(slot);
        } catch (RuntimeException ex) {
            redis.delete(claim);
            throw ex;
        }
    }

    private void createDrop(long slot) {
        Instant now = clock.instant();
        Instant slotStart = Instant.ofEpochMilli(slot * SLOT.toMillis());
        Shoe shoe = SHOES.get((int) (slot % SHOES.size()));
        Product product = products.findFirstByName(shoe.name()).orElseGet(() ->
                products.save(new Product(shoe.name(), shoe.description(), null, shoe.pricePaise(), now)));
        Sale sale = sales.save(new Sale(
                product, STOCK, 1, slotStart.plus(COUNTDOWN), slotStart.plus(SLOT), now));
        log.info("Created demo drop {} of {}, starting at {}", sale.getId(), shoe.name(), sale.getStartsAt());
    }
}
