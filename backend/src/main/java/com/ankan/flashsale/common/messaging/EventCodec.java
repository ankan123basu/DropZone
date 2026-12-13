package com.ankan.flashsale.common.messaging;

import com.ankan.flashsale.common.tracing.TraceParent;
import com.ankan.flashsale.common.web.CorrelationIdFilter;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Converts events to and from JSON text.
 *
 * <p>Kafka carries plain strings and this class does the parsing inside the listener. With a JSON deserializer, a
 * malformed message would fail before the listener is reached, where it is harder to send to a dead-letter topic.
 */
@Component
public class EventCodec {

    private final JsonMapper json;
    private final Clock clock;
    private final TraceParent traceParent;

    public EventCodec(JsonMapper json, Clock clock, TraceParent traceParent) {
        this.json = json;
        this.clock = clock;
        this.traceParent = traceParent;
    }

    public String encode(UUID eventId, String eventType, Object payload) {
        return json.writeValueAsString(new EventEnvelope(
                eventId,
                eventType,
                clock.instant(),
                MDC.get(CorrelationIdFilter.MDC_KEY),
                traceParent.current(),
                json.valueToTree(payload)));
    }

    public EventEnvelope decode(String message) {
        return json.readValue(message, EventEnvelope.class);
    }

    public <T> T payload(EventEnvelope event, Class<T> type) {
        return json.treeToValue(event.payload(), type);
    }
}
