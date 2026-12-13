package com.ankan.flashsale.reconciliation;

import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.order.OrderRepository;
import com.ankan.flashsale.order.OrderRepository.StatusCount;
import com.ankan.flashsale.order.OrderStatus;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleProperties;
import com.ankan.flashsale.sale.SaleRepository;
import com.ankan.flashsale.sale.SaleStatus;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Checks for each sale that the units in Redis and Postgres add up to its total stock.
 *
 * <p>The two stores cannot be read at the same instant, and a unit is in neither of them for the moment between a claim
 * and its order. During a rush a single look therefore often seems wrong. But a real error does not go away by itself,
 * so one look at which the numbers add up proves that nothing is lost.
 */
@Service
public class ReconciliationService {

    private static final int MAX_LOOKS = 5;
    private static final Duration BETWEEN_LOOKS = Duration.ofMillis(200);
    private static final Set<OrderStatus> HOLDS_A_UNIT = Set.of(OrderStatus.PENDING_PAYMENT, OrderStatus.PAID);

    private final SaleRepository sales;
    private final OrderRepository orders;
    private final StockService stockService;
    private final SaleProperties saleProperties;
    private final Clock clock;

    public ReconciliationService(
            SaleRepository sales,
            OrderRepository orders,
            StockService stockService,
            SaleProperties saleProperties,
            Clock clock) {
        this.sales = sales;
        this.orders = orders;
        this.stockService = stockService;
        this.saleProperties = saleProperties;
        this.clock = clock;
    }

    /** All started sales whose Redis data still exists, those with a problem first. */
    public List<SaleCheck> check() {
        List<SaleCheck> results = new ArrayList<>();
        List<Sale> unclear = sales.findStartedEndingAfter(clock.instant().minus(saleProperties.redisRetention()));
        for (int look = 1; !unclear.isEmpty(); look++) {
            List<Sale> lookAgain = new ArrayList<>();
            Map<UUID, Long> activeOrders = countActiveOrders(unclear);
            for (Sale sale : unclear) {
                SaleCheck check = SaleCheck.of(
                        sale, stockService.counters(sale.getId()), activeOrders.getOrDefault(sale.getId(), 0L));
                if (check.stock() == null && sale.getStatus() == SaleStatus.ENDED) {
                    // Nothing is left to compare, and nobody can buy any more.
                    continue;
                }
                if (check.isBalanced() || look == MAX_LOOKS) {
                    results.add(check);
                } else {
                    lookAgain.add(sale);
                }
            }
            unclear = lookAgain;
            if (!unclear.isEmpty()) {
                pause();
            }
        }
        results.sort(Comparator.comparing(SaleCheck::isBalanced));
        return results;
    }

    /**
     * Must run before Redis is read. An order that appears in between is then at most missing from the sum. The other
     * way round, its unit would be counted in both stores, and that looks like an oversell.
     */
    private Map<UUID, Long> countActiveOrders(List<Sale> checked) {
        return orders.countByStatus(checked.stream().map(Sale::getId).toList()).stream()
                .filter(row -> HOLDS_A_UNIT.contains(row.status()))
                .collect(Collectors.groupingBy(StatusCount::saleId, Collectors.summingLong(StatusCount::count)));
    }

    private static void pause() {
        try {
            Thread.sleep(BETWEEN_LOOKS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during reconciliation", ex);
        }
    }
}
