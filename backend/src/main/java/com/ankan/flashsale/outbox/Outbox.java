package com.ankan.flashsale.outbox;

import com.ankan.flashsale.common.messaging.EventCodec;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records events in the same transaction as the change they describe.
 *
 * <p>Saving to Postgres and sending to Kafka cannot be made one atomic step. If a crash came between the two, either an
 * order would exist that nobody heard of, or an event would describe an order that was rolled back. Writing both the
 * order and the event to Postgres avoids that, and {@link OutboxRelay} sends the event afterwards.
 */
@Component
public class Outbox {

    private final OutboxRepository events;
    private final EventCodec codec;
    private final Clock clock;

    public Outbox(OutboxRepository events, EventCodec codec, Clock clock) {
        this.events = events;
        this.codec = codec;
        this.clock = clock;
    }

    /** MANDATORY makes a call outside a transaction fail, because the guarantee above would not hold there. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String aggregateType, UUID aggregateId, String eventType, Object payload) {
        UUID eventId = UUID.randomUUID();
        events.save(new OutboxEvent(
                eventId,
                aggregateType,
                aggregateId,
                eventType,
                codec.encode(eventId, eventType, payload),
                clock.instant()));
    }
}
