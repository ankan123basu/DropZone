package com.ankan.flashsale.order;

import com.ankan.flashsale.inventory.Reservation;
import java.time.Instant;

/** Announces that a unit was reserved in Redis and now needs an order. */
public record ReservationCreated(Reservation reservation, int quantity, Instant occurredAt) {
}
