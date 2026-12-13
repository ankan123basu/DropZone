package com.ankan.flashsale.payment;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.order.Order;
import com.ankan.flashsale.order.OrderEvent;
import com.ankan.flashsale.order.OrderProperties;
import com.ankan.flashsale.order.OrderRepository;
import com.ankan.flashsale.outbox.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mock payments. No money moves, but the rules against charging twice are real.
 *
 * <p>A real gateway must not be called inside this transaction, because that would hold a row lock and a database
 * connection for as long as the gateway takes. It would need a PENDING payment first and a second step afterwards.
 */
@Service
public class PaymentService {

    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final Outbox outbox;
    private final OrderProperties orderProperties;
    private final Clock clock;

    public PaymentService(
            OrderRepository orders,
            PaymentRepository payments,
            Outbox outbox,
            OrderProperties orderProperties,
            Clock clock) {
        this.orders = orders;
        this.payments = payments;
        this.outbox = outbox;
        this.orderProperties = orderProperties;
        this.clock = clock;
    }

    @Transactional
    public PaymentResponse pay(UUID orderId, UUID userId, UUID idempotencyKey) {
        // The row lock makes simultaneous payments of one order, and the expiry job, take turns.
        Order order = orders.lockByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found."));
        // Includes the user, so that two users who send the same key do not collide.
        String scopedKey = userId + ":" + idempotencyKey;

        return switch (order.getStatus()) {
            case PAID -> replay(order, scopedKey);
            case EXPIRED -> throw expired();
            case CANCELLED -> throw new ApiException(ErrorCode.ORDER_NOT_PAYABLE, "This order was cancelled.");
            case PENDING_PAYMENT -> charge(order, scopedKey);
        };
    }

    private PaymentResponse charge(Order order, String scopedKey) {
        Instant now = clock.instant();
        // The expiry job runs only every so often. The deadline counts even if the job has not reached this order.
        if (!now.isBefore(order.getCreatedAt().plus(orderProperties.reservationTtl()))) {
            throw expired();
        }
        Payment payment = payments.save(new Payment(order.getId(), scopedKey, now));
        order.markPaid(now);
        outbox.add(OrderEvent.AGGREGATE, order.getId(), OrderEvent.PAID, OrderEvent.from(order));
        return PaymentResponse.from(payment);
    }

    /** A retry of the successful request gets the same answer. A new attempt is told that nothing more is due. */
    private PaymentResponse replay(Order order, String scopedKey) {
        return payments.findByOrderId(order.getId())
                .filter(payment -> payment.getIdempotencyKey().equals(scopedKey))
                .map(PaymentResponse::from)
                .orElseThrow(() -> new ApiException(ErrorCode.ORDER_ALREADY_PAID, "This order is already paid."));
    }

    private static ApiException expired() {
        return new ApiException(ErrorCode.ORDER_EXPIRED, "The time to pay has run out and the pair was released.");
    }
}
