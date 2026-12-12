package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.inventory.StockService;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Loads upcoming sales into Redis and moves sales through SCHEDULED, LIVE and ENDED.
 *
 * <p>The status in Postgres is for display. The reserve script decides by Redis's clock whether a purchase is
 * allowed, so a late run of this job cannot open or close a sale at the wrong time.
 *
 * <p>Only SCHEDULED sales are ever loaded. If Redis loses the data of a LIVE sale, reloading it would put units
 * that are already sold back on sale, so purchases are refused instead.
 */
@Component
@WorkerOnly
public class SaleLifecycleJob {

    private static final Logger log = LoggerFactory.getLogger(SaleLifecycleJob.class);

    private final SaleRepository sales;
    private final StockService stockService;
    private final SaleProperties properties;
    private final Clock clock;

    public SaleLifecycleJob(
            SaleRepository sales, StockService stockService, SaleProperties properties, Clock clock) {
        this.sales = sales;
        this.stockService = stockService;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${dropzone.sale.lifecycle-interval}")
    public void run() {
        Instant now = clock.instant();
        // Close first, so a sale whose whole window was missed is never loaded.
        sales.markEnded(now);
        for (Sale sale : sales.findByStatusAndStartsAtLessThanEqual(
                SaleStatus.SCHEDULED, now.plus(properties.warmUpLead()))) {
            try {
                prepare(sale, now);
            } catch (RuntimeException ex) {
                // One bad sale must not block the others. It stays SCHEDULED, so the next run retries it.
                log.error("Could not prepare sale {}", sale.getId(), ex);
            }
        }
    }

    private void prepare(Sale sale, Instant now) {
        boolean loaded = stockService.warmUp(
                sale.getId(),
                sale.getTotalStock(),
                sale.getPerUserLimit(),
                sale.getStartsAt(),
                sale.getEndsAt(),
                sale.getEndsAt().plus(properties.redisRetention()));
        if (loaded) {
            log.info("Loaded sale {} into Redis with {} units", sale.getId(), sale.getTotalStock());
        }
        if (sale.isOpenAt(now) && sales.markLive(sale.getId()) == 1) {
            log.info("Sale {} is live", sale.getId());
        }
    }
}
