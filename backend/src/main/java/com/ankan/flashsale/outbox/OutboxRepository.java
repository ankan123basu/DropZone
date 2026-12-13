package com.ankan.flashsale.outbox;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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

    long countByPublishedAtIsNull();

    List<OutboxEvent> findByAggregateId(UUID aggregateId);
}
