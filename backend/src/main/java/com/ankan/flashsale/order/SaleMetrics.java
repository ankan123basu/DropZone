package com.ankan.flashsale.order;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.order.SaleStats.Entry;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.ToLongFunction;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publishes the state of each sale as gauges. The numbers describe Redis and Postgres, not this process, so only the
 * worker reports them. With several workers, take the maximum and not the sum.
 */
@Component
@WorkerOnly
public class SaleMetrics {

    private final SaleStatsService stats;
    private final MultiGauge stock;
    private final MultiGauge waiting;
    private final MultiGauge inFlight;
    private final AtomicLong outboxPending;

    public SaleMetrics(SaleStatsService stats, MeterRegistry registry) {
        this.stats = stats;
        this.stock = gauge(registry, "dropzone.stock.remaining", "Units left in Redis");
        this.waiting = gauge(registry, "dropzone.queue.length", "Users in the waiting room");
        this.inFlight = gauge(registry, "dropzone.reservations.in.flight", "Reservations without an order yet");
        this.outboxPending = registry.gauge("dropzone.outbox.pending", new AtomicLong());
    }

    @Scheduled(fixedDelayString = "${dropzone.metrics.refresh-interval}")
    public void refresh() {
        SaleStats current = stats.current();
        outboxPending.set(current.outboxPending());
        // Only sales that are in Redis. A sale that has not been warmed up has no live numbers.
        List<Entry> loaded = current.sales().stream().filter(sale -> sale.stock() != null).toList();
        report(stock, loaded, Entry::stock);
        report(waiting, loaded, Entry::waiting);
        report(inFlight, loaded, Entry::inFlight);
    }

    /** Overwriting removes the sales that are no longer listed. Otherwise the number of time series would only grow. */
    private static void report(MultiGauge gauge, List<Entry> sales, ToLongFunction<Entry> value) {
        gauge.register(sales.stream().map(sale -> MultiGauge.Row.of(tags(sale), value.applyAsLong(sale))).toList(), true);
    }

    private static Tags tags(Entry sale) {
        return Tags.of("saleId", sale.saleId().toString(), "product", sale.productName());
    }

    private static MultiGauge gauge(MeterRegistry registry, String name, String description) {
        return MultiGauge.builder(name).description(description).register(registry);
    }
}
