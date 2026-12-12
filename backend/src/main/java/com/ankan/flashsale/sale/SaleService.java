package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SaleService {

    private final SaleRepository sales;
    private final ProductRepository products;
    private final Clock clock;

    public SaleService(SaleRepository sales, ProductRepository products, Clock clock) {
        this.sales = sales;
        this.products = products;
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
