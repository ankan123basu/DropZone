package com.ankan.flashsale.payment;

import com.ankan.flashsale.auth.AuthenticatedUser;
import com.ankan.flashsale.auth.CurrentUser;
import com.ankan.flashsale.common.role.ApiOnly;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/orders/{orderId}/pay")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    public PaymentResponse pay(
            @PathVariable UUID orderId,
            @CurrentUser AuthenticatedUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey) {
        return paymentService.pay(orderId, user.id(), idempotencyKey);
    }
}
