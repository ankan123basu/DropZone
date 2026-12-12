package com.ankan.flashsale.product;

import java.time.Instant;
import java.util.UUID;

public record ProductResponse(
        UUID id, String name, String description, String imageUrl, long pricePaise, Instant createdAt) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getImageUrl(),
                product.getPricePaise(),
                product.getCreatedAt());
    }
}
