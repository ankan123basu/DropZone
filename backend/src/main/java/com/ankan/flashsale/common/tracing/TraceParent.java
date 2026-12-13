package com.ankan.flashsale.common.tracing;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.transport.ReceiverContext;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Carries a trace across the outbox.
 *
 * <p>HTTP and Kafka pass the trace on in a header. An outbox event waits in Postgres and is sent later by another
 * thread, so the trace has to be stored with it, in the standard W3C {@code traceparent} format.
 */
@Component
public class TraceParent {

    private static final String HEADER = "traceparent";

    private final ObjectProvider<Tracer> tracer;
    private final ObservationRegistry observations;

    public TraceParent(ObjectProvider<Tracer> tracer, ObservationRegistry observations) {
        this.tracer = tracer;
        this.observations = observations;
    }

    /** The current trace, or null if there is none. */
    public String current() {
        Tracer available = tracer.getIfAvailable();
        Span span = available == null ? null : available.currentSpan();
        if (span == null || span.context().traceId().isEmpty()) {
            return null;
        }
        TraceContext context = span.context();
        return "00-%s-%s-%s".formatted(
                context.traceId(), context.spanId(), Boolean.TRUE.equals(context.sampled()) ? "01" : "00");
    }

    /** Runs the work as a part of a stored trace. Without one it just runs the work. */
    public <T> T continueIn(String traceParent, String name, Supplier<T> work) {
        if (traceParent == null) {
            return work.get();
        }
        return Observation.createNotStarted(name, () -> {
            ReceiverContext<Map<String, String>> context = new ReceiverContext<>(Map::get);
            context.setCarrier(Map.of(HEADER, traceParent));
            return context;
        }, observations).observe(work);
    }
}
