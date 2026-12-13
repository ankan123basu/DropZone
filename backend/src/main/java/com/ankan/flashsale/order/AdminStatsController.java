package com.ankan.flashsale.order;

import com.ankan.flashsale.common.role.ApiOnly;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/admin/stats")
public class AdminStatsController {

    private final SaleStatsService statsService;

    public AdminStatsController(SaleStatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping
    public SaleStats stats() {
        return statsService.current();
    }
}
