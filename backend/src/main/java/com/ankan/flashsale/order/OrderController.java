package com.ankan.flashsale.order;

import com.ankan.flashsale.auth.AuthenticatedUser;
import com.ankan.flashsale.auth.CurrentUser;
import com.ankan.flashsale.common.role.ApiOnly;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /** The newest 50 orders. Clients find the order for a purchase by its {@code reservationId}. */
    @GetMapping("/me")
    public List<OrderResponse> mine(@CurrentUser AuthenticatedUser user) {
        return orderService.findRecent(user.id());
    }

    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return orderService.get(id, user.id());
    }
}
