package com.ankan.flashsale.order;

import java.util.UUID;

/** The unit is held, but its order is created asynchronously, so the status is always PENDING at this point. */
public record PurchaseResponse(UUID reservationId, String status) {

    static PurchaseResponse pending(UUID reservationId) {
        return new PurchaseResponse(reservationId, "PENDING");
    }
}
