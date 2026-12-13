package com.ankan.flashsale.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Locks the next unpublished events. SKIP LOCKED makes a second relay take the following rows instead of waiting
     * for, or repeating, the ones this relay is sending.
     */
    @Query(nativeQuery = true, value = """
            SELECT * FROM outbox_events
            WHERE published_at IS NULL
            ORDER BY created_at, id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED""")
    List<OutboxEvent> lockUnpublished(int limit);

    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = """
            DELETE FROM outbox_events WHERE id IN (
                SELECT id FROM outbox_events WHERE published_at < :cutoff LIMIT :limit FOR UPDATE SKIP LOCKED)""")
    int deletePublishedBefore(Instant cutoff, int limit);

    long countByPublishedAtIsNull();

    List<OutboxEvent> findByAggregateId(UUID aggregateId);
}
