package com.ankan.flashsale.common.messaging;

import com.ankan.flashsale.common.web.CorrelationIdFilter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

@Component
public class EventSender {

    private static final Logger log = LoggerFactory.getLogger(EventSender.class);

    private final KafkaTemplate<String, String> kafka;

    public EventSender(KafkaTemplate<String, String> kafka) {
        this.kafka = kafka;
    }

    /** The result completes once all in-sync replicas have stored the event. Events with one key stay in order. */
    public CompletableFuture<SendResult<String, String>> send(
            String topic, String key, String message, String correlationId) {
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, key, message);
        if (correlationId != null) {
            record.headers().add(CorrelationIdFilter.HEADER, correlationId.getBytes(StandardCharsets.UTF_8));
        }
        return kafka.send(record);
    }

    /** Connects to Kafka at startup. Otherwise the first buyers of a sale would wait for it. */
    @EventListener(ApplicationReadyEvent.class)
    void connect() {
        try {
            kafka.partitionsFor(Topics.RESERVATIONS_CREATED);
        } catch (RuntimeException ex) {
            log.warn("Could not connect to Kafka at startup; the first send will try again", ex);
        }
    }
}
