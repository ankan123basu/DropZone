package com.ankan.flashsale.common.messaging;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** The common shape of every event. {@code correlationId} is the request ID of the HTTP call that caused it. */
public record EventEnvelope(
        UUID eventId, String eventType, Instant occurredAt, String correlationId, JsonNode payload) {
}
