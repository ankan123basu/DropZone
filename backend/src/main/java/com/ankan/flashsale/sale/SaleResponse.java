package com.ankan.flashsale.sale;

import com.ankan.flashsale.product.ProductResponse;
import java.time.Instant;
import java.util.UUID;

public record SaleResponse(
        UUID id,
        ProductResponse product,
        int totalStock,
        int perUserLimit,
        Instant startsAt,
        Instant endsAt,
        SaleStatus status) {

    public static SaleResponse from(Sale sale) {
        return new SaleResponse(
                sale.getId(),
                ProductResponse.from(sale.getProduct()),
                sale.getTotalStock(),
                sale.getPerUserLimit(),
                sale.getStartsAt(),
                sale.getEndsAt(),
                sale.getStatus());
    }
}
