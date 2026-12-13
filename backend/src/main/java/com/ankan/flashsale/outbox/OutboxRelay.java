package com.ankan.flashsale.outbox;

import com.ankan.flashsale.common.messaging.EventCodec;
import com.ankan.flashsale.common.messaging.EventEnvelope;
import com.ankan.flashsale.common.messaging.EventSender;
import com.ankan.flashsale.common.messaging.Topics;
import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.common.tracing.TraceParent;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends outbox events to Kafka.
 *
 * <p>Delivery is at least once. If the relay crashes after sending but before its commit, the events stay unpublished
 * in Postgres and are sent again, so consumers must tolerate duplicates.
 */
@Component
@WorkerOnly
public class OutboxRelay {

    static final int BATCH_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final EventSender sender;
    private final EventCodec codec;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final TraceParent traceParent;

    public OutboxRelay(
            OutboxRepository outbox,
            EventSender sender,
            EventCodec codec,
            TransactionTemplate transaction,
            Clock clock,
            TraceParent traceParent) {
        this.outbox = outbox;
        this.sender = sender;
        this.codec = codec;
        this.transaction = transaction;
        this.clock = clock;
        this.traceParent = traceParent;
    }

    @Scheduled(fixedDelayString = "${dropzone.outbox.relay-interval}")
    public void run() {
        // A full batch means that more events are probably waiting. A failure ends the run until the next interval.
        int published;
        do {
            published = transaction.execute(status -> publishBatch());
        } while (published == BATCH_SIZE);
    }

    private int publishBatch() {
        List<OutboxEvent> batch = outbox.lockUnpublished(BATCH_SIZE);
        // Send everything first and wait afterwards. Waiting after each send would take one round trip per event.
        Map<OutboxEvent, CompletableFuture<?>> sends = new LinkedHashMap<>();
        for (OutboxEvent event : batch) {
            try {
                sends.put(event, send(event));
            } catch (RuntimeException ex) {
                // Thrown when Kafka is unreachable. The rest of the batch would each block on it too.
                recordFailure(event, ex);
                break;
            }
        }

        int published = 0;
        for (var send : sends.entrySet()) {
            try {
                send.getValue().join();
                send.getKey().markPublished(clock.instant());
                published++;
            } catch (RuntimeException ex) {
                recordFailure(send.getKey(), ex);
            }
        }
        return published;
    }

    private CompletableFuture<?> send(OutboxEvent event) {
        EventEnvelope envelope = codec.decode(event.getPayload());
        return traceParent.continueIn(envelope.traceParent(), "outbox.relay", () -> sender.send(
                Topics.ORDERS_EVENTS,
                event.getAggregateId().toString(),
                event.getPayload(),
                envelope.correlationId()));
    }

    private static void recordFailure(OutboxEvent event, RuntimeException ex) {
        event.recordFailure();
        log.warn("Could not publish outbox event {} (attempt {}): {}",
                event.getId(), event.getAttempts(), ex.toString());
    }
}
