package com.ankan.flashsale.inventory;

/**
 * A sale's live numbers, all read at the same moment.
 *
 * @param stock    units left, or null if the sale is not in Redis
 * @param inFlight reservations that the worker has not turned into an order yet
 * @param released reservations whose unit went back on sale
 * @param waiting  users in the waiting room
 * @param admitted users who may buy right now
 */
public record SaleCounters(Integer stock, long inFlight, long released, long waiting, long admitted) {
}
