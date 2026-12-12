package com.ankan.flashsale.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "products")
public class Product {

    // Version 7 UUIDs increase over time, so new rows go to the end of the primary-key index.
    // Random UUIDs would scatter inserts across it and slow down large tables.
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private String name;

    private String description;

    private String imageUrl;

    @Column(nullable = false)
    private long pricePaise;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Product() {
        // Required by JPA
    }

    public Product(String name, String description, String imageUrl, long pricePaise, Instant createdAt) {
        this.name = name;
        this.description = description;
        this.imageUrl = imageUrl;
        this.pricePaise = pricePaise;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public long getPricePaise() {
        return pricePaise;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
