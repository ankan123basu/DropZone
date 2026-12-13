package com.ankan.flashsale.payment;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.order.Order;
import com.ankan.flashsale.order.OrderEvent;
import com.ankan.flashsale.order.OrderProperties;
import com.ankan.flashsale.order.OrderRepository;
import com.ankan.flashsale.outbox.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Expires orders that were not paid in time.
 *
 * <p>It does not touch Redis itself. If it did, a crash between the two stores would lose the unit. It records an
 * OrderExpired event in the same transaction instead, and {@link ExpiredOrderConsumer} releases the unit.
 */
@Component
@WorkerOnly
public class OrderExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryJob.class);
    private static final int BATCH_SIZE = 100;

    private final OrderRepository orders;
    private final Outbox outbox;
    private final OrderProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public OrderExpiryJob(
            OrderRepository orders,
            Outbox outbox,
            OrderProperties properties,
            TransactionTemplate transaction,
            Clock clock) {
        this.orders = orders;
        this.outbox = outbox;
        this.properties = properties;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${dropzone.order.expiry-interval}")
    public void run() {
        int expired;
        do {
            expired = transaction.execute(status -> expireBatch());
        } while (expired == BATCH_SIZE);
    }

    private int expireBatch() {
        Instant now = clock.instant();
        // An order that is being paid right now is locked, and SKIP LOCKED passes over it.
        List<Order> batch = orders.lockUnpaidCreatedBefore(now.minus(properties.reservationTtl()), BATCH_SIZE);
        for (Order order : batch) {
            order.markExpired(now);
            outbox.add(OrderEvent.AGGREGATE, order.getId(), OrderEvent.EXPIRED, OrderEvent.from(order));
        }
        if (!batch.isEmpty()) {
            log.info("Expired {} unpaid orders", batch.size());
        }
        return batch.size();
    }
}
