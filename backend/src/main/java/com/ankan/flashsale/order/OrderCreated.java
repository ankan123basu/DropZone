package com.ankan.flashsale.order;

import java.util.UUID;

public record OrderCreated(
        UUID orderId, UUID reservationId, UUID saleId, UUID userId, int quantity, long amountPaise) {

    static OrderCreated from(Order order) {
        return new OrderCreated(
                order.getId(),
                order.getReservationId(),
                order.getSaleId(),
                order.getUserId(),
                order.getQuantity(),
                order.getAmountPaise());
    }
}
