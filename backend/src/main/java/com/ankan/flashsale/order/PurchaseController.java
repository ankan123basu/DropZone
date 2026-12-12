package com.ankan.flashsale.order;

import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Until login arrives in Phase 3, the buyer is whoever the {@code X-Demo-User-Id} header says. Anyone can forge
 * that header, so this controller does not exist in production.
 */
@RestController
@RequestMapping("/api/sales/{saleId}/purchase")
@Profile("!prod")
public class PurchaseController {

    static final String USER_HEADER = "X-Demo-User-Id";
    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = purchaseService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PurchaseResponse purchase(
            @PathVariable UUID saleId,
            @RequestHeader(USER_HEADER) UUID userId,
            @RequestHeader(IDEMPOTENCY_HEADER) UUID idempotencyKey) {
        return purchaseService.purchase(saleId, userId, idempotencyKey);
    }
}
