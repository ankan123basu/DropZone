package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.role.ApiOnly;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/admin/sales")
public class AdminSaleController {

    private final SaleService saleService;

    public AdminSaleController(SaleService saleService) {
        this.saleService = saleService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SaleResponse create(@Valid @RequestBody CreateSaleRequest request) {
        return saleService.create(request);
    }

    /** Returns the new sale that replaces this one. */
    @PostMapping("/{id}/reset")
    @ResponseStatus(HttpStatus.CREATED)
    public SaleResponse reset(@PathVariable UUID id) {
        return saleService.reset(id);
    }
}
