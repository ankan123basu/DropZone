package com.ankan.flashsale.order;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** {@code payBefore} is the deadline while the order is unpaid, and null otherwise. */
public record OrderResponse(
        UUID id,
        UUID reservationId,
        UUID saleId,
        String productName,
        int quantity,
        long amountPaise,
        OrderStatus status,
        Instant createdAt,
        Instant payBefore) {

    static OrderResponse from(Order order, String productName, Duration reservationTtl) {
        return new OrderResponse(
                order.getId(),
                order.getReservationId(),
                order.getSaleId(),
                productName,
                order.getQuantity(),
                order.getAmountPaise(),
                order.getStatus(),
                order.getCreatedAt(),
                order.getStatus() == OrderStatus.PENDING_PAYMENT
                        ? order.getCreatedAt().plus(reservationTtl)
                        : null);
    }
}
