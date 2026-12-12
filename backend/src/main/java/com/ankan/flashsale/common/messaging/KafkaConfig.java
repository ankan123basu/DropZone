package com.ankan.flashsale.common.messaging;

import com.ankan.flashsale.common.web.CorrelationIdFilter;
import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

@Configuration(proxyBeanMethods = false)
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    /** The broker does not create topics by itself, so that each one gets a deliberate number of partitions. */
    @Bean
    KafkaAdmin.NewTopics topics() {
        return new KafkaAdmin.NewTopics(
                // Six partitions allow up to six consumers to share the work.
                TopicBuilder.name(Topics.RESERVATIONS_CREATED).partitions(6).build(),
                TopicBuilder.name(Topics.ORDERS_EVENTS).partitions(6).build(),
                TopicBuilder.name(Topics.RESERVATIONS_CREATED + Topics.DLT_SUFFIX).partitions(1).build(),
                TopicBuilder.name(Topics.ORDERS_EVENTS + Topics.DLT_SUFFIX).partitions(1).build());
    }

    /** Spring Boot applies this to every {@code @KafkaListener}. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafka) {
        // Dead-letter topics have one partition, so the original partition number cannot be reused.
        DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(
                kafka, (record, ex) -> new TopicPartition(record.topic() + Topics.DLT_SUFFIX, 0));
        ConsumerRecordRecoverer recoverer = (record, ex) -> {
            log.error("Giving up on {}-{}@{}", record.topic(), record.partition(), record.offset(), ex);
            if (!record.topic().endsWith(Topics.DLT_SUFFIX)) {
                deadLetters.accept(record, ex);
            }
        };

        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer);
        handler.setBackOffFunction((record, ex) -> backOffFor(ex));
        return handler;
    }

    static BackOff backOffFor(Exception ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof JacksonException || cause instanceof DataIntegrityViolationException) {
                // Broken JSON or an unknown user will not fix itself, and every retry delays the good messages behind
                // this one. For a duplicate order, the dead-letter consumer sees that the order exists.
                return new FixedBackOff(0, 0);
            }
            if (cause instanceof TransientDataAccessException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof CannotCreateTransactionException) {
                // Postgres or Redis is down, so every message would fail. Wait for it however long it takes: giving up
                // would cancel the purchases of buyers who were already told that they succeeded.
                ExponentialBackOff untilRecovery = new ExponentialBackOff(500, 2);
                untilRecovery.setMaxInterval(10_000);
                return untilRecovery;
            }
        }
        // Probably a problem with this one message. Three attempts in total, then the dead-letter topic.
        ExponentialBackOff twoRetries = new ExponentialBackOff(500, 2);
        twoRetries.setMaxAttempts(2);
        return twoRetries;
    }

    /** Puts the request ID of the original HTTP call on the consumer's log lines. */
    @Bean
    RecordInterceptor<String, String> correlationIdInterceptor() {
        return new RecordInterceptor<>() {
            @Override
            public ConsumerRecord<String, String> intercept(
                    ConsumerRecord<String, String> record, Consumer<String, String> consumer) {
                Header header = record.headers().lastHeader(CorrelationIdFilter.HEADER);
                if (header != null) {
                    MDC.put(CorrelationIdFilter.MDC_KEY, new String(header.value(), StandardCharsets.UTF_8));
                }
                return record;
            }

            @Override
            public void afterRecord(ConsumerRecord<String, String> record, Consumer<String, String> consumer) {
                MDC.remove(CorrelationIdFilter.MDC_KEY);
            }
        };
    }
}
