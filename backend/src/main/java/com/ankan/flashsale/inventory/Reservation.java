package com.ankan.flashsale.inventory;

import java.util.UUID;

/** One unit held for one user. */
public record Reservation(UUID id, UUID saleId, UUID userId, UUID idempotencyKey) {

    /**
     * The entry kept until the worker claims the reservation. It carries everything needed to release the unit, so a
     * reservation stranded by a crash can be recovered from Redis alone.
     */
    String inFlightEntry() {
        return id + inFlightSuffix(userId, idempotencyKey);
    }

    static Reservation fromInFlightEntry(UUID saleId, String entry) {
        String[] parts = entry.split(":");
        return new Reservation(
                UUID.fromString(parts[0]), saleId, UUID.fromString(parts[1]), UUID.fromString(parts[2]));
    }

    /** The part of the entry that is known before the reservation ID is. */
    static String inFlightSuffix(UUID userId, UUID idempotencyKey) {
        return ":" + userId + ":" + idempotencyKey;
    }
}
