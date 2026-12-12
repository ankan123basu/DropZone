package com.ankan.flashsale.inventory;

import java.util.UUID;

/**
 * Names of the Redis keys that belong to one sale.
 *
 * <p>The braces around the sale ID are a Redis Cluster hash tag: the cluster hashes only the part inside them,
 * so all of a sale's keys land on the same node. A Lua script that uses several keys requires that.
 */
record SaleKeys(UUID saleId) {

    String config() {
        return key("config");
    }

    String stock() {
        return key("stock");
    }

    String userCount(UUID userId) {
        return key("user:" + userId);
    }

    /** Includes the user, so that one user's key can never return another user's reservation. */
    String idempotency(UUID userId, UUID idempotencyKey) {
        return key("idem:" + userId + ":" + idempotencyKey);
    }

    String inFlight() {
        return key("inflight");
    }

    String released() {
        return key("released");
    }

    private String key(String suffix) {
        return "sale:{" + saleId + "}:" + suffix;
    }
}
