package com.ankan.flashsale.order;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    long countBySaleId(UUID saleId);

    Optional<Order> findByReservationId(UUID reservationId);

    Optional<Order> findByIdAndUserId(UUID id, UUID userId);

    List<Order> findTop50ByUserIdOrderByCreatedAtDesc(UUID userId);
}
