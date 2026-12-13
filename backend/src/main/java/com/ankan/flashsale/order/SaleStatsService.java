package com.ankan.flashsale.order;

import com.ankan.flashsale.inventory.SaleCounters;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.order.OrderRepository.StatusCount;
import com.ankan.flashsale.order.SaleStats.Entry;
import com.ankan.flashsale.outbox.OutboxRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Live numbers for the dashboard. They come from Redis and Postgres and not from counters in this process, so they are
 * the same on every API instance and survive a restart.
 */
@Service
public class SaleStatsService {

    private static final Duration KEEP_ENDED = Duration.ofHours(1);
    private static final int MAX_SALES = 20;

    private final SaleRepository sales;
    private final OrderRepository orders;
    private final OutboxRepository outbox;
    private final StockService stockService;
    private final Clock clock;

    public SaleStatsService(
            SaleRepository sales,
            OrderRepository orders,
            OutboxRepository outbox,
            StockService stockService,
            Clock clock) {
        this.sales = sales;
        this.orders = orders;
        this.outbox = outbox;
        this.stockService = stockService;
        this.clock = clock;
    }

    /** The newest sales, including those that ended within the last hour. */
    @Transactional(readOnly = true)
    public SaleStats current() {
        Instant now = clock.instant();
        List<Sale> recent = sales.findNewestEndingAfter(now.minus(KEEP_ENDED), Limit.of(MAX_SALES));
        Map<UUID, Map<OrderStatus, Long>> orderCounts = countOrders(recent.stream().map(Sale::getId).toList());
        List<Entry> entries = recent.stream()
                .map(sale -> entry(sale, orderCounts.getOrDefault(sale.getId(), Map.of())))
                .toList();
        return new SaleStats(now, outbox.countByPublishedAtIsNull(), entries);
    }

    private Map<UUID, Map<OrderStatus, Long>> countOrders(List<UUID> saleIds) {
        Map<UUID, Map<OrderStatus, Long>> counts = new HashMap<>();
        for (StatusCount row : orders.countByStatus(saleIds)) {
            counts.computeIfAbsent(row.saleId(), id -> new EnumMap<>(OrderStatus.class)).put(row.status(), row.count());
        }
        return counts;
    }

    private Entry entry(Sale sale, Map<OrderStatus, Long> orderCounts) {
        SaleCounters counters = stockService.counters(sale.getId());
        Long reserved = counters.stock() == null
                ? null
                : sale.getTotalStock() - counters.stock() + counters.released();
        return new Entry(
                sale.getId(),
                sale.getProduct().getName(),
                sale.getStatus(),
                sale.getStartsAt(),
                sale.getEndsAt(),
                sale.getTotalStock(),
                counters.stock(),
                reserved,
                counters.inFlight(),
                counters.waiting(),
                counters.admitted(),
                orderCounts);
    }
}
