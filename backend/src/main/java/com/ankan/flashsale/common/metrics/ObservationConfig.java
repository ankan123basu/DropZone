package com.ankan.flashsale.common.metrics;

import io.micrometer.observation.ObservationPredicate;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.exporter.SpanExportingPredicate;
import io.opentelemetry.api.trace.SpanId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/** Decides what is worth a metric and a trace. */
@Configuration(proxyBeanMethods = false)
public class ObservationConfig {

    /**
     * Health checks and scrapes are noise. A stock stream stays open for minutes, which would ruin every latency
     * figure.
     */
    @Bean
    ObservationPredicate ignoredRequests() {
        return (name, context) -> {
            if (context instanceof ServerRequestObservationContext request && request.getCarrier() != null) {
                String path = request.getCarrier().getRequestURI();
                return !path.startsWith("/actuator") && !path.endsWith("/stream");
            }
            return true;
        };
    }

    /**
     * The scheduled jobs ask Redis something every second. Without a request around it, such a call says nothing.
     *
     * <p>This cannot be an ObservationPredicate, because the Redis client sets the parent only after that has run.
     */
    @Bean
    SpanExportingPredicate noClientCallsWithoutARequest() {
        return span -> span.getKind() != Span.Kind.CLIENT || SpanId.isValid(String.valueOf(span.getParentId()));
    }
}
