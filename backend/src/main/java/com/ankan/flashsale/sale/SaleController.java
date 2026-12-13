package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.role.ApiOnly;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@ApiOnly
@SecurityRequirements // Public
@RequestMapping("/api/sales")
public class SaleController {

    private final SaleService saleService;
    private final StockStream stockStream;

    public SaleController(SaleService saleService, StockStream stockStream) {
        this.saleService = saleService;
        this.stockStream = stockStream;
    }

    @GetMapping
    public List<SaleResponse> liveAndUpcoming() {
        return saleService.findLiveAndUpcoming();
    }

    @GetMapping("/{id}")
    public SaleResponse get(@PathVariable UUID id) {
        return saleService.get(id);
    }

    @GetMapping(path = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable UUID id) {
        return stockStream.subscribe(id);
    }
}
