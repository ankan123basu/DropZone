package com.ankan.flashsale.outbox;

import com.ankan.flashsale.common.role.WorkerOnly;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes events that were sent long ago. Unsent events are never deleted, however old they are. */
@Component
@WorkerOnly
public class OutboxCleanupJob {

    static final int BATCH_SIZE = 1000;

    private static final Logger log = LoggerFactory.getLogger(OutboxCleanupJob.class);

    private final OutboxRepository outbox;
    private final Clock clock;
    private final Duration retention;

    public OutboxCleanupJob(
            OutboxRepository outbox, Clock clock, @Value("${dropzone.outbox.retention}") Duration retention) {
        this.outbox = outbox;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${dropzone.outbox.cleanup-interval}")
    public void run() {
        int total = 0;
        int deleted;
        do {
            // Each batch is a transaction of its own, so a large cleanup never holds locks for long.
            deleted = outbox.deletePublishedBefore(clock.instant().minus(retention), BATCH_SIZE);
            total += deleted;
        } while (deleted == BATCH_SIZE);
        if (total > 0) {
            log.info("Deleted {} old outbox events", total);
        }
    }
}
