package com.ankan.flashsale.sale;

import com.ankan.flashsale.product.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "sales")
public class Sale {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(nullable = false)
    private int totalStock;

    @Column(nullable = false)
    private int perUserLimit;

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SaleStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Sale() {
        // Required by JPA
    }

    public Sale(Product product, int totalStock, int perUserLimit, Instant startsAt, Instant endsAt, Instant createdAt) {
        this.product = product;
        this.totalStock = totalStock;
        this.perUserLimit = perUserLimit;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.status = SaleStatus.SCHEDULED;
        this.createdAt = createdAt;
    }

    /** Whether {@code now} falls inside the sale window. The start is inclusive and the end is exclusive. */
    public boolean isOpenAt(Instant now) {
        return !now.isBefore(startsAt) && now.isBefore(endsAt);
    }

    /** Ends a sale that has started before its planned time. */
    void endEarly(Instant now) {
        if (now.isBefore(endsAt)) {
            endsAt = now;
        }
        status = SaleStatus.ENDED;
    }

    public UUID getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public int getTotalStock() {
        return totalStock;
    }

    public int getPerUserLimit() {
        return perUserLimit;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public SaleStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
