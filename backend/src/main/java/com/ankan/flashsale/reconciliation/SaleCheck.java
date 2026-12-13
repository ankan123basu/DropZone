package com.ankan.flashsale.reconciliation;

import com.ankan.flashsale.inventory.SaleCounters;
import com.ankan.flashsale.sale.Sale;
import java.util.UUID;

/**
 * Do the units of one sale add up?
 *
 * @param stock        units left in Redis, or null if Redis has no data for this sale
 * @param inFlight     reserved units without an order yet
 * @param activeOrders orders that hold a unit: unpaid and paid ones
 * @param difference   units found minus {@code totalStock}
 */
public record SaleCheck(
        UUID saleId,
        String productName,
        int totalStock,
        Integer stock,
        long inFlight,
        long activeOrders,
        long difference,
        Result result) {

    public enum Result {
        BALANCED,
        /** Units that nobody can buy. No harm to buyers, but lost sales. */
        MISSING_UNITS,
        /** More units are sold or on sale than exist. This must never happen. */
        OVERSOLD,
        /** The sale is open, but Redis has lost its data, so every purchase is refused. */
        NOT_IN_REDIS
    }

    static SaleCheck of(Sale sale, SaleCounters counters, long activeOrders) {
        long difference = counters.stock() == null
                ? 0
                : counters.stock() + counters.inFlight() + activeOrders - sale.getTotalStock();
        return new SaleCheck(
                sale.getId(),
                sale.getProduct().getName(),
                sale.getTotalStock(),
                counters.stock(),
                counters.inFlight(),
                activeOrders,
                difference,
                resultOf(counters.stock(), difference));
    }

    private static Result resultOf(Integer stock, long difference) {
        if (stock == null) {
            return Result.NOT_IN_REDIS;
        }
        if (difference == 0) {
            return Result.BALANCED;
        }
        return difference > 0 ? Result.OVERSOLD : Result.MISSING_UNITS;
    }

    boolean isBalanced() {
        return result == Result.BALANCED;
    }
}
