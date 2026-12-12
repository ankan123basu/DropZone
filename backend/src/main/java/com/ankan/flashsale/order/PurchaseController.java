package com.ankan.flashsale.order;

import com.ankan.flashsale.auth.AuthenticatedUser;
import com.ankan.flashsale.auth.CurrentUser;
import com.ankan.flashsale.common.role.ApiOnly;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/sales/{saleId}/purchase")
public class PurchaseController {

    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = purchaseService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PurchaseResponse purchase(
            @PathVariable UUID saleId,
            @CurrentUser AuthenticatedUser user,
            @RequestHeader(IDEMPOTENCY_HEADER) UUID idempotencyKey) {
        return purchaseService.purchase(saleId, user.id(), idempotencyKey);
    }
}
