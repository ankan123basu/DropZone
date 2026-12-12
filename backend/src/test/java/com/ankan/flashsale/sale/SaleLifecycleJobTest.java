package com.ankan.flashsale.sale;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class SaleLifecycleJobTest extends AbstractIntegrationTest {

    @Autowired
    private SaleLifecycleJob job;

    @Autowired
    private StockService stockService;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    @Autowired
    private StringRedisTemplate redis;

    private final Instant now = Instant.now();

    @Test
    void loadsASaleShortlyBeforeItStarts() {
        UUID soon = save(now.plusSeconds(50), now.plusSeconds(600));
        UUID later = save(now.plusSeconds(300), now.plusSeconds(600));

        job.run();

        assertThat(stockService.remaining(soon)).hasValue(10);
        assertThat(status(soon)).isEqualTo(SaleStatus.SCHEDULED);
        assertThat(stockService.remaining(later)).isEmpty();
    }

    @Test
    void marksSalesLiveAndEnded() {
        UUID live = save(now.minusSeconds(60), now.plusSeconds(600));
        UUID over = save(now.minusSeconds(600), now.minusSeconds(60));

        job.run();

        assertThat(status(live)).isEqualTo(SaleStatus.LIVE);
        assertThat(status(over)).isEqualTo(SaleStatus.ENDED);
        assertThat(stockService.remaining(over)).isEmpty();
    }

    @Test
    void doesNotRefillALiveSaleAfterRedisLosesItsData() {
        UUID saleId = save(now.minusSeconds(60), now.plusSeconds(600));
        job.run();
        redis.delete(redis.keys("sale:{" + saleId + "}:*"));

        job.run();

        assertThat(stockService.remaining(saleId)).isEmpty();
    }

    private SaleStatus status(UUID saleId) {
        return sales.findById(saleId).orElseThrow().getStatus();
    }

    private UUID save(Instant startsAt, Instant endsAt) {
        Product product = products.save(new Product("Air Zero", null, null, 100, now));
        return sales.save(new Sale(product, 10, 1, startsAt, endsAt, now)).getId();
    }
}
