package com.ankan.flashsale.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOffExecution;
import tools.jackson.databind.json.JsonMapper;

class KafkaConfigTest {

    @Test
    void anOutageIsRetriedUntilItIsOver() {
        assertThat(retries(new CannotCreateTransactionException("postgres down"), 1_000)).isEqualTo(1_000);
        assertThat(retries(new RedisConnectionFailureException("redis down"), 1_000)).isEqualTo(1_000);
    }

    @Test
    void anUnexpectedErrorIsTriedThreeTimes() {
        assertThat(retries(new IllegalStateException("unexpected"), 1_000)).isEqualTo(2);
    }

    @Test
    void aRowThatPostgresRejectsIsNotRetried() {
        assertThat(retries(new DataIntegrityViolationException("unknown user"), 1_000)).isZero();
    }

    @Test
    void brokenJsonIsNotRetried() {
        Exception broken = null;
        try {
            JsonMapper.shared().readTree("{not json");
        } catch (Exception ex) {
            broken = ex;
        }
        assertThat(retries(broken, 1_000)).isZero();
    }

    private static int retries(Exception cause, int max) {
        BackOffExecution backOff = KafkaConfig.backOffFor(new ListenerExecutionFailedException("failed", cause)).start();
        int retries = 0;
        while (retries < max && backOff.nextBackOff() != BackOffExecution.STOP) {
            retries++;
        }
        return retries;
    }
}
