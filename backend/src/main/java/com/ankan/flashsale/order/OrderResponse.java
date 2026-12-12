package com.ankan.flashsale.order;

import java.time.Instant;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID reservationId,
        UUID saleId,
        int quantity,
        long amountPaise,
        OrderStatus status,
        Instant createdAt) {

    static OrderResponse from(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getReservationId(),
                order.getSaleId(),
                order.getQuantity(),
                order.getAmountPaise(),
                order.getStatus(),
                order.getCreatedAt());
    }
}
