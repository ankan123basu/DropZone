package com.ankan.flashsale.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * An order for one reservation.
 *
 * <p>The sale and user are plain IDs, not JPA relations: orders are written in bulk from events that already
 * carry the IDs, so loading the related rows would be wasted queries. Foreign keys still protect integrity.
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false, unique = true)
    private UUID reservationId;

    @Column(nullable = false, updatable = false)
    private UUID saleId;

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private long amountPaise;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private int version;

    protected Order() {
        // Required by JPA
    }

    public Order(UUID reservationId, UUID saleId, UUID userId, int quantity, long amountPaise, Instant createdAt) {
        this.reservationId = reservationId;
        this.saleId = saleId;
        this.userId = userId;
        this.quantity = quantity;
        this.amountPaise = amountPaise;
        this.status = OrderStatus.PENDING_PAYMENT;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    /** Only for a new order that stands for a failed reservation. */
    void cancel() {
        this.status = OrderStatus.CANCELLED;
    }

    public void markPaid(Instant now) {
        leavePending(OrderStatus.PAID, now);
    }

    public void markExpired(Instant now) {
        leavePending(OrderStatus.EXPIRED, now);
    }

    /** Both transitions start from PENDING_PAYMENT, so an order can never be both paid and expired. */
    private void leavePending(OrderStatus next, Instant now) {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Order " + id + " is " + status + " and cannot become " + next);
        }
        status = next;
        updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getReservationId() {
        return reservationId;
    }

    public UUID getSaleId() {
        return saleId;
    }

    public UUID getUserId() {
        return userId;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getAmountPaise() {
        return amountPaise;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
