package com.ankan.flashsale.inventory;

import java.util.UUID;

/** {@code reservationId} is null when the outcome is a rejection. */
public record ReservationResult(Outcome outcome, UUID reservationId) {

    /** These names are returned by {@code reserve_stock.lua}. */
    public enum Outcome {
        /** A new unit was reserved. */
        RESERVED,
        /** The same request was already accepted, and the worker has claimed it. */
        REPLAYED,
        /** The same request was already accepted, but the worker has not claimed it yet. Its event may be lost. */
        REPLAYED_IN_FLIGHT,
        SALE_NOT_ACTIVE,
        LIMIT_REACHED,
        SOLD_OUT,
        /** The user has not come to the front of the waiting room, or took too long after that. */
        NOT_ADMITTED
    }
}
