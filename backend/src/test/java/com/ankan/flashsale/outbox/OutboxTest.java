package com.ankan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ankan.flashsale.AbstractWorkerTest;
import com.ankan.flashsale.common.messaging.EventCodec;
import com.ankan.flashsale.common.messaging.EventSender;
import com.ankan.flashsale.common.messaging.Topics;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxTest extends AbstractWorkerTest {

    @Autowired
    private Outbox outbox;

    @Autowired
    private OutboxRepository events;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private EventCodec codec;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private Clock clock;

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    private final UUID aggregateId = UUID.randomUUID();

    @Test
    void aRolledBackTransactionLeavesNoEvent() {
        transaction.executeWithoutResult(status -> {
            addEvent();
            status.setRollbackOnly();
        });

        assertThat(events.findByAggregateId(aggregateId)).isEmpty();
    }

    @Test
    void refusesToRecordAnEventOutsideATransaction() {
        assertThatThrownBy(this::addEvent).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void publishesAnEventOnceAndMarksIt() {
        transaction.executeWithoutResult(status -> addEvent());

        relay.run();
        relay.run();

        OutboxEvent event = theEvent();
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(messagesForAggregate()).singleElement().satisfies(record ->
                assertThat(codec.decode(record.value()).eventId()).isEqualTo(event.getId()));
    }

    @Test
    void anEventSurvivesAKafkaOutage() {
        transaction.executeWithoutResult(status -> addEvent());
        EventSender broken = mock(EventSender.class);
        when(broken.send(any(), any(), any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        relayWith(broken).run();

        assertThat(theEvent().getPublishedAt()).isNull();
        assertThat(theEvent().getAttempts()).isEqualTo(1);

        relay.run();
        assertThat(theEvent().getPublishedAt()).isNotNull();
        assertThat(messagesForAggregate()).hasSize(1);
    }

    @Test
    void anEventSurvivesARelayCrash() {
        transaction.executeWithoutResult(status -> addEvent());
        EventSender crashing = mock(EventSender.class);
        // An Error is not handled by the relay, so it rolls the transaction back as a crash would.
        when(crashing.send(any(), any(), any(), any())).thenThrow(new OutOfMemoryError("simulated crash"));

        assertThatThrownBy(() -> relayWith(crashing).run()).isInstanceOf(OutOfMemoryError.class);
        assertThat(theEvent().getPublishedAt()).isNull();

        relay.run();
        assertThat(theEvent().getPublishedAt()).isNotNull();
    }

    private void addEvent() {
        outbox.add("Order", aggregateId, "OrderCreated", Map.of("orderId", aggregateId));
    }

    private OutboxEvent theEvent() {
        return events.findByAggregateId(aggregateId).getFirst();
    }

    private OutboxRelay relayWith(EventSender sender) {
        return new OutboxRelay(events, sender, codec, transaction, clock);
    }

    private List<ConsumerRecord<String, String>> messagesForAggregate() {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        // A new group reads the topic from the start.
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("test-" + UUID.randomUUID(), "")) {
            consumer.subscribe(List.of(Topics.ORDERS_EVENTS));
            long deadline = System.nanoTime() + Duration.ofSeconds(8).toNanos();
            while (System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(record -> {
                    if (aggregateId.toString().equals(record.key())) {
                        found.add(record);
                    }
                });
            }
        }
        return found;
    }
}
