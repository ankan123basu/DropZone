package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SaleService {

    private static final Duration RESET_COUNTDOWN = Duration.ofSeconds(30);

    private final SaleRepository sales;
    private final ProductRepository products;
    private final StockService stockService;
    private final Clock clock;

    public SaleService(SaleRepository sales, ProductRepository products, StockService stockService, Clock clock) {
        this.sales = sales;
        this.products = products;
        this.stockService = stockService;
        this.clock = clock;
    }

    @Transactional
    public SaleResponse create(CreateSaleRequest request) {
        Product product = products.findById(request.productId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Product not found."));
        Sale sale = sales.save(new Sale(
                product,
                request.totalStock(),
                request.perUserLimit(),
                request.startsAt(),
                request.endsAt(),
                clock.instant()));
        return SaleResponse.from(sale);
    }

    /**
     * Starts a demo over: closes the sale and opens an identical one shortly afterwards.
     *
     * <p>The old sale is never refilled. Its late events and expiring orders could then change the new stock.
     */
    @Transactional
    public SaleResponse reset(UUID id) {
        Sale old = sales.findWithProductById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Sale not found."));
        Instant now = clock.instant();
        if (!now.isAfter(old.getStartsAt())) {
            throw new ApiException(ErrorCode.SALE_NOT_ACTIVE, "This sale has not started, so there is nothing to reset.");
        }
        Duration length = Duration.between(old.getStartsAt(), old.getEndsAt());
        Instant startsAt = now.plus(RESET_COUNTDOWN);
        Sale fresh = sales.save(new Sale(
                old.getProduct(), old.getTotalStock(), old.getPerUserLimit(), startsAt, startsAt.plus(length), now));
        old.endEarly(now);
        // Last, so that a database error leaves the sale open. Should the commit fail after this, the old sale is closed
        // without a replacement, and the admin can reset it again.
        stockService.end(id);
        return SaleResponse.from(fresh);
    }

    @Transactional(readOnly = true)
    public List<SaleResponse> findLiveAndUpcoming() {
        return sales.findLiveAndUpcoming(clock.instant()).stream().map(SaleResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public SaleResponse get(UUID id) {
        return sales.findWithProductById(id)
                .map(SaleResponse::from)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Sale not found."));
    }
}
