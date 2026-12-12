package com.ankan.flashsale.order;

import com.ankan.flashsale.common.messaging.EventCodec;
import com.ankan.flashsale.common.messaging.EventSender;
import com.ankan.flashsale.common.messaging.Topics;
import com.ankan.flashsale.common.web.CorrelationIdFilter;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
class KafkaReservationEventPublisher implements ReservationEventPublisher {

    static final String EVENT_TYPE = "ReservationCreated";

    // Longer than the producer's own delivery timeout, so the producer normally reports its result first.
    private static final Duration MAX_WAIT = Duration.ofSeconds(6);

    private final EventCodec codec;
    private final EventSender sender;

    KafkaReservationEventPublisher(EventCodec codec, EventSender sender) {
        this.codec = codec;
        this.sender = sender;
    }

    @Override
    public void publish(ReservationCreated event) {
        String message = codec.encode(UUID.randomUUID(), EVENT_TYPE, event);
        String key = event.reservation().id().toString();
        try {
            // Wait for the acknowledgement. Answering "accepted" before Kafka has the event could lose a purchase.
            sender.send(Topics.RESERVATIONS_CREATED, key, message, MDC.get(CorrelationIdFilter.MDC_KEY))
                    .get(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("Kafka did not acknowledge reservation " + key, ex);
        }
    }
}
