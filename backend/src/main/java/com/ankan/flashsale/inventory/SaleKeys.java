package com.ankan.flashsale.inventory;

import java.util.UUID;

/**
 * Names of the Redis keys that belong to one sale.
 *
 * <p>The braces around the sale ID are a Redis Cluster hash tag: the cluster hashes only the part inside them,
 * so all of a sale's keys land on the same node. A Lua script that uses several keys requires that.
 */
public record SaleKeys(UUID saleId) {

    public String config() {
        return key("config");
    }

    public String stock() {
        return key("stock");
    }

    public String userCount(UUID userId) {
        return key("user:" + userId);
    }

    /** Includes the user, so that one user's key can never return another user's reservation. */
    public String idempotency(UUID userId, UUID idempotencyKey) {
        return key("idem:" + userId + ":" + idempotencyKey);
    }

    public String inFlight() {
        return key("inflight");
    }

    public String released() {
        return key("released");
    }

    /** The waiting room: users by the time they joined. */
    public String queue() {
        return key("queue");
    }

    /** Users who may buy now, by the time their admission ends. */
    public String admitted() {
        return key("admitted");
    }

    /** Exists for a moment after each batch of admissions. */
    public String lastBatch() {
        return key("last-batch");
    }

    private String key(String suffix) {
        return "sale:{" + saleId + "}:" + suffix;
    }
}
