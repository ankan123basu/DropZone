package com.ankan.flashsale.demo;

import com.ankan.flashsale.common.role.ApiOnly;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Exists only in the {@code naive} profile. See {@link NaivePurchaseService} for why it is broken. */
@RestController
@ApiOnly
@RequestMapping("/api/naive/sales/{saleId}")
@Profile("naive")
public class NaivePurchaseController {

    public record PurchaseResponse(UUID orderId) {
    }

    private final NaivePurchaseService naivePurchaseService;

    public NaivePurchaseController(NaivePurchaseService naivePurchaseService) {
        this.naivePurchaseService = naivePurchaseService;
    }

    @PostMapping("/purchase")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseResponse purchase(@PathVariable UUID saleId) {
        return new PurchaseResponse(naivePurchaseService.purchase(saleId));
    }

    @GetMapping("/result")
    public NaivePurchaseService.Result result(@PathVariable UUID saleId) {
        return naivePurchaseService.result(saleId);
    }
}
