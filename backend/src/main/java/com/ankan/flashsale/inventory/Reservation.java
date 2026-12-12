package com.ankan.flashsale.inventory;

import java.util.UUID;

/** One unit held for one user. */
public record Reservation(UUID id, UUID saleId, UUID userId, UUID idempotencyKey) {

    /**
     * The entry kept while no order exists yet. It carries everything needed to release the unit, so a
     * reservation stranded by a crash can be recovered from Redis alone.
     */
    String inFlightEntry() {
        return id + inFlightSuffix(userId, idempotencyKey);
    }

    /** The part of the entry that is known before the reservation ID is. */
    static String inFlightSuffix(UUID userId, UUID idempotencyKey) {
        return ":" + userId + ":" + idempotencyKey;
    }
}
