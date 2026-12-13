package com.ankan.flashsale.order;

import java.util.UUID;

/** The payload of every event about an order. The event type says what happened to it. */
public record OrderEvent(
        UUID orderId, UUID reservationId, UUID saleId, UUID userId, int quantity, long amountPaise) {

    public static final String AGGREGATE = "Order";
    public static final String CREATED = "OrderCreated";
    public static final String PAID = "OrderPaid";
    public static final String EXPIRED = "OrderExpired";

    public static OrderEvent from(Order order) {
        return new OrderEvent(
                order.getId(),
                order.getReservationId(),
                order.getSaleId(),
                order.getUserId(),
                order.getQuantity(),
                order.getAmountPaise());
    }
}
