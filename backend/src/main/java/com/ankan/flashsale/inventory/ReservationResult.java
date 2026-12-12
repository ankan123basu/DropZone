package com.ankan.flashsale.inventory;

import java.util.UUID;

/** {@code reservationId} is null when the outcome is a rejection. */
public record ReservationResult(Outcome outcome, UUID reservationId) {

    /** These names are returned by {@code reserve_stock.lua}. */
    public enum Outcome {
        /** A new unit was reserved. */
        RESERVED,
        /** The same request was already accepted and its order exists. */
        REPLAYED,
        /** The same request was already accepted, but no order exists yet. Its event may never have been sent. */
        REPLAYED_IN_FLIGHT,
        SALE_NOT_ACTIVE,
        LIMIT_REACHED,
        SOLD_OUT
    }
}
