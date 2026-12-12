/**
 * Transactional outbox: the entity and the relay that publishes pending rows to Kafka.
 *
 * <p>Delivery is at-least-once, so every consumer of these events must be idempotent.
 */
package com.ankan.flashsale.outbox;
