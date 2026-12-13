package com.ankan.flashsale.common.messaging;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The common shape of every event.
 *
 * @param correlationId the request ID of the HTTP call that caused it
 * @param traceParent   the trace that it belongs to, or null
 */
public record EventEnvelope(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        String correlationId,
        String traceParent,
        JsonNode payload) {
}
