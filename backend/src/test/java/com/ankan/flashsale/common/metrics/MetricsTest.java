package com.ankan.flashsale.common.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ankan.flashsale.AbstractWorkerTest;
import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.inventory.SaleKeys;
import com.ankan.flashsale.order.PurchaseService;
import com.ankan.flashsale.order.SaleMetrics;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The names here are what Grafana queries, so a rename must fail a test and not just empty a graph. */
class MetricsTest extends AbstractWorkerTest {

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private SaleMetrics saleMetrics;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private MockMvcTester mvc;

    @Test
    void countsPurchasesByResult() {
        UUID saleId = openSale(1, 1);
        UUID winner = createUser();
        UUID tooLate = createUser();
        admit(saleId, winner, tooLate);
        double reservedBefore = value("dropzone_purchase_total{", "result=\"reserved\"");
        double soldOutBefore = value("dropzone_purchase_total{", "result=\"sold_out\"");

        purchaseService.purchase(saleId, winner, UUID.randomUUID());
        assertThatThrownBy(() -> purchaseService.purchase(saleId, tooLate, UUID.randomUUID()))
                .isInstanceOf(ApiException.class);

        assertThat(value("dropzone_purchase_total{", "result=\"reserved\"")).isEqualTo(reservedBefore + 1);
        assertThat(value("dropzone_purchase_total{", "result=\"sold_out\"")).isEqualTo(soldOutBefore + 1);
        assertThat(scrape()).contains("dropzone_reservation_latency_seconds_bucket");
    }

    @Test
    void reportsTheStockAndQueueOfEachSale() {
        UUID saleId = openSale(5, 1);
        UUID buyer = createUser();
        admit(saleId, buyer);
        redis.opsForZSet().add(new SaleKeys(saleId).queue(), UUID.randomUUID().toString(), 1);
        purchaseService.purchase(saleId, buyer, UUID.randomUUID());

        saleMetrics.refresh();

        String sale = "saleId=\"" + saleId + "\"";
        assertThat(value("dropzone_stock_remaining{", sale)).isEqualTo(4);
        assertThat(value("dropzone_queue_length{", sale)).isEqualTo(1);
        assertThat(scrape()).contains("dropzone_outbox_pending", "dropzone_reservations_in_flight{");
    }

    private double value(String name, String label) {
        return scrape().lines()
                .filter(line -> line.startsWith(name) && line.contains(label))
                .mapToDouble(line -> Double.parseDouble(line.substring(line.lastIndexOf(' ') + 1)))
                .findFirst()
                .orElse(0);
    }

    private String scrape() {
        var result = mvc.get().uri("/actuator/prometheus").exchange();
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
