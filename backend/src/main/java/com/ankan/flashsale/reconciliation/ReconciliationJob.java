package com.ankan.flashsale.reconciliation;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.reconciliation.SaleCheck.Result;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.TimeGauge;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the check regularly and raises the alarm.
 *
 * <p>A sale must have the same kind of problem in two runs in a row. After a crash the worker's messages are delivered
 * again only after a while, and until then their units are missing without being lost.
 *
 * <p>It only reports. A program that corrects stock by itself could turn a mistake in the check into a real oversell.
 */
@Component
@WorkerOnly
public class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final ReconciliationService reconciliation;
    private final Clock clock;
    private volatile Map<UUID, Result> suspects = Map.of();
    private volatile List<SaleCheck> confirmed = List.of();
    private volatile long lastRun;

    public ReconciliationJob(ReconciliationService reconciliation, MeterRegistry registry, Clock clock) {
        this.reconciliation = reconciliation;
        this.clock = clock;
        this.lastRun = clock.millis();
        for (Result result : Result.values()) {
            if (result != Result.BALANCED) {
                Gauge.builder("dropzone.reconciliation.mismatch", () -> count(result))
                        .description("Sales whose units do not add up, by problem")
                        .tag("problem", result.name().toLowerCase(Locale.ROOT))
                        .register(registry);
            }
        }
        // If the check itself stops working, the gauge above would stay at a comforting 0.
        TimeGauge.builder("dropzone.reconciliation.last.run", () -> lastRun, TimeUnit.MILLISECONDS)
                .description("When the check last finished, as Unix time")
                .register(registry);
    }

    @Scheduled(fixedDelayString = "${dropzone.reconciliation.interval}")
    public void run() {
        List<SaleCheck> problems = reconciliation.check().stream().filter(check -> !check.isBalanced()).toList();
        Map<UUID, Result> before = suspects;
        confirmed = problems.stream().filter(check -> before.get(check.saleId()) == check.result()).toList();
        suspects = problems.stream().collect(Collectors.toMap(SaleCheck::saleId, SaleCheck::result));
        lastRun = clock.millis();
        for (SaleCheck check : confirmed) {
            log.error("ALERT reconciliation: {}", check);
        }
    }

    List<SaleCheck> confirmed() {
        return confirmed;
    }

    private long count(Result result) {
        return confirmed.stream().filter(check -> check.result() == result).count();
    }
}
