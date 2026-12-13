package com.ankan.flashsale.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Counts how purchase attempts end, and times the atomic reservation in Redis. */
@Component
public class PurchaseMetrics {

    public static final String UNAVAILABLE = "unavailable";
    public static final String RATE_LIMITED = "rate_limited";

    private final MeterRegistry registry;
    private final Timer reservationLatency;

    public PurchaseMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.reservationLatency = Timer.builder("dropzone.reservation.latency")
                .description("Time for the atomic stock reservation in Redis, including the network")
                .register(registry);
    }

    public void count(String result) {
        Counter.builder("dropzone.purchase")
                .description("Purchase attempts by result")
                .tag("result", result)
                .register(registry)
                .increment();
    }

    public <T> T timeReservation(Supplier<T> reservation) {
        return reservationLatency.record(reservation);
    }
}
