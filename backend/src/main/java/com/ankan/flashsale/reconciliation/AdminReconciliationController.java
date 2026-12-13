package com.ankan.flashsale.reconciliation;

import com.ankan.flashsale.common.role.ApiOnly;
import java.time.Clock;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/admin/reconciliation")
public class AdminReconciliationController {

    private final ReconciliationService reconciliation;
    private final Clock clock;

    public AdminReconciliationController(ReconciliationService reconciliation, Clock clock) {
        this.reconciliation = reconciliation;
        this.clock = clock;
    }

    /** Checks at the moment of the request, so any API instance can answer and the result is never out of date. */
    @GetMapping
    public ReconciliationReport check() {
        List<SaleCheck> sales = reconciliation.check();
        return new ReconciliationReport(
                clock.instant(), sales.stream().allMatch(SaleCheck::isBalanced), sales);
    }
}
