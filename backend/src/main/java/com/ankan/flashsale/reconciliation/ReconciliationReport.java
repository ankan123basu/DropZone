package com.ankan.flashsale.reconciliation;

import java.time.Instant;
import java.util.List;

/** @param balanced whether every sale adds up right now */
public record ReconciliationReport(Instant checkedAt, boolean balanced, List<SaleCheck> sales) {
}
