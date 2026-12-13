package com.ankan.flashsale.sale;

/** {@code stock} is null when Redis does not hold the sale, so that the number is unknown. */
public record StockUpdate(Integer stock, SaleStatus status) {
}
