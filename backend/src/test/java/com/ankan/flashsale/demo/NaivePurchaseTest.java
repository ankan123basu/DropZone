package com.ankan.flashsale.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Checks that the naive endpoint looks correct when buyers arrive one at a time, which is why this kind of bug
 * gets through testing. The overselling itself depends on timing, so k6 demonstrates it instead.
 */
@ActiveProfiles("naive")
class NaivePurchaseTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    private final Instant now = Instant.now();

    @Test
    void sellsExactlyTheStockWhenBuyersArriveOneAtATime() {
        UUID saleId = saleStartingAt(now.minusSeconds(60));

        assertThat(purchase(saleId)).hasStatus(201);
        assertThat(purchase(saleId)).hasStatus(201);
        assertThat(purchase(saleId)).hasStatus(409).bodyJson().extractingPath("$.code").isEqualTo("SOLD_OUT");

        var result = mvc.get().uri("/api/naive/sales/{id}/result", saleId).exchange();
        assertThat(result).bodyJson().extractingPath("$.orders").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.oversold").isEqualTo(0);
    }

    @Test
    void rejectsPurchasesBeforeTheSaleOpens() {
        assertThat(purchase(saleStartingAt(now.plusSeconds(600))))
                .hasStatus(409)
                .bodyJson().extractingPath("$.code").isEqualTo("SALE_NOT_ACTIVE");
    }

    private UUID saleStartingAt(Instant startsAt) {
        Product product = products.save(new Product("Air Zero", null, null, 100, now));
        return sales.save(new Sale(product, 2, 1, startsAt, now.plusSeconds(3600), now)).getId();
    }

    private MvcTestResult purchase(UUID saleId) {
        return mvc.post().uri("/api/naive/sales/{id}/purchase", saleId).exchange();
    }
}
