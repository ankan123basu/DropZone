package com.ankan.flashsale.common.metrics;

import io.micrometer.observation.ObservationPredicate;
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

    /** The scheduled jobs ask Redis something every second. Without a request around it, such a trace says nothing. */
    @Bean
    ObservationPredicate redisOnlyInsideARequest() {
        return (name, context) -> !name.startsWith("lettuce") || context.getParentObservation() != null;
    }
}
