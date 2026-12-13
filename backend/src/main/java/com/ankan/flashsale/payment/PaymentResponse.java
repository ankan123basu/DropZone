package com.ankan.flashsale.payment;

import com.ankan.flashsale.order.OrderStatus;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID paymentId, UUID orderId, PaymentStatus status, OrderStatus orderStatus, Instant paidAt) {

    static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(), payment.getOrderId(), payment.getStatus(), OrderStatus.PAID, payment.getCreatedAt());
    }
}
