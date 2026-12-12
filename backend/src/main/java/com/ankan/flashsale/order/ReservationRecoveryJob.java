package com.ankan.flashsale.order;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.sale.SaleProperties;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publishes the events of reservations that nobody has claimed for a while.
 *
 * <p>This happens when the API reserved a unit and then crashed or timed out before publishing, and the buyer never
 * retried. Without this job the unit would stay reserved until the sale ended. Publishing an event that was only slow
 * to arrive does no harm, because the consumer ignores duplicates.
 */
@Component
@WorkerOnly
public class ReservationRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationRecoveryJob.class);
    private static final int MAX_PER_SALE = 500;

    private final SaleRepository sales;
    private final StockService stockService;
    private final ReservationEventPublisher publisher;
    private final SaleProperties saleProperties;
    private final Clock clock;
    private final Duration unclaimedAfter;

    public ReservationRecoveryJob(
            SaleRepository sales,
            StockService stockService,
            ReservationEventPublisher publisher,
            SaleProperties saleProperties,
            Clock clock,
            @Value("${dropzone.purchase.recover-after}") Duration unclaimedAfter) {
        this.sales = sales;
        this.stockService = stockService;
        this.publisher = publisher;
        this.saleProperties = saleProperties;
        this.clock = clock;
        this.unclaimedAfter = unclaimedAfter;
    }

    @Scheduled(fixedDelayString = "${dropzone.purchase.recovery-interval}")
    public void run() {
        Instant now = clock.instant();
        // Ended sales are included for as long as their Redis data exists.
        for (UUID saleId : sales.findStartedIdsEndingAfter(now.minus(saleProperties.redisRetention()))) {
            for (Reservation reservation : stockService.unclaimedSince(
                    saleId, now.minus(unclaimedAfter), MAX_PER_SALE)) {
                try {
                    publisher.publish(new ReservationCreated(reservation, 1));
                    stockService.postponeRecovery(reservation, now);
                    log.warn("Recovered reservation {}", reservation.id());
                } catch (RuntimeException ex) {
                    log.error("Could not recover reservation {}, trying again later", reservation.id(), ex);
                    // Kafka is probably down, and each further attempt would block for seconds.
                    return;
                }
            }
        }
    }
}
