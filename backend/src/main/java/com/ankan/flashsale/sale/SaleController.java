package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.role.ApiOnly;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@SecurityRequirements // Public
@RequestMapping("/api/sales")
public class SaleController {

    private final SaleService saleService;

    public SaleController(SaleService saleService) {
        this.saleService = saleService;
    }

    @GetMapping
    public List<SaleResponse> liveAndUpcoming() {
        return saleService.findLiveAndUpcoming();
    }

    @GetMapping("/{id}")
    public SaleResponse get(@PathVariable UUID id) {
        return saleService.get(id);
    }
}
