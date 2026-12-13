package com.ankan.flashsale.order;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    record StatusCount(UUID saleId, OrderStatus status, long count) {
    }

    @Query("""
            SELECT new com.ankan.flashsale.order.OrderRepository$StatusCount(o.saleId, o.status, COUNT(o))
            FROM Order o WHERE o.saleId IN :saleIds GROUP BY o.saleId, o.status""")
    List<StatusCount> countByStatus(Collection<UUID> saleIds);

    long countBySaleId(UUID saleId);

    Optional<Order> findByReservationId(UUID reservationId);

    Optional<Order> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id AND o.userId = :userId")
    Optional<Order> lockByIdAndUserId(UUID id, UUID userId);

    @Query(nativeQuery = true, value = """
            SELECT * FROM orders
            WHERE status = 'PENDING_PAYMENT' AND created_at <= :cutoff
            ORDER BY created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED""")
    List<Order> lockUnpaidCreatedBefore(Instant cutoff, int limit);

    List<Order> findTop50ByUserIdOrderByCreatedAtDesc(UUID userId);
}
