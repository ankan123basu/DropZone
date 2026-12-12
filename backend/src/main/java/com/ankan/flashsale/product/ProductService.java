package com.ankan.flashsale.product;

import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository products;
    private final Clock clock;

    public ProductService(ProductRepository products, Clock clock) {
        this.products = products;
        this.clock = clock;
    }

    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        Product product = products.save(new Product(
                request.name(), request.description(), request.imageUrl(), request.pricePaise(), clock.instant()));
        return ProductResponse.from(product);
    }
}
