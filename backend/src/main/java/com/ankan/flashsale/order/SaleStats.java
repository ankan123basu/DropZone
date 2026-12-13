package com.ankan.flashsale.order;

import com.ankan.flashsale.sale.SaleStatus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the live dashboard shows. {@code at} lets the client turn two totals into a rate. */
public record SaleStats(Instant at, long outboxPending, List<Entry> sales) {

    /**
     * @param stock    units left, or null if the sale is not in Redis
     * @param reserved reservations ever made, including those whose unit was released again
     */
    public record Entry(
            UUID saleId,
            String productName,
            SaleStatus status,
            Instant startsAt,
            Instant endsAt,
            int totalStock,
            Integer stock,
            Long reserved,
            long inFlight,
            long waiting,
            long admitted,
            Map<OrderStatus, Long> orders) {
    }
}
