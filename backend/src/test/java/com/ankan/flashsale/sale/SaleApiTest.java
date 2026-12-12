package com.ankan.flashsale.sale;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class SaleApiTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    private final Instant now = Instant.now();
    private Product product;

    @BeforeEach
    void createProduct() {
        product = products.save(new Product("Air Zero", null, null, 1299900, now));
    }

    @Test
    void createsASaleAsScheduled() {
        var result = create(product.getId(), 100, now.plusSeconds(60), now.plusSeconds(3600));

        assertThat(result).hasStatus(201);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("SCHEDULED");
        assertThat(result).bodyJson().extractingPath("$.product.id").isEqualTo(product.getId().toString());
    }

    @Test
    void rejectsAnUnknownProduct() {
        var result = create(UUID.randomUUID(), 100, now, now.plusSeconds(3600));

        assertThat(result).hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }

    @Test
    void rejectsInvalidSales() {
        assertThat(create(product.getId(), 0, now, now.plusSeconds(3600))).hasStatus(400);
        assertThat(create(product.getId(), 100, now.plusSeconds(3600), now.plusSeconds(60)))
                .hasStatus(400)
                .bodyText().contains("endsAt must be after startsAt");
        assertThat(create(product.getId(), 100, now.minusSeconds(60), now.minusSeconds(30))).hasStatus(400);
    }

    @Test
    void listsLiveAndUpcomingSalesButNotEndedOnes() {
        UUID live = save(now.minusSeconds(60), now.plusSeconds(3600));
        UUID upcoming = save(now.plusSeconds(60), now.plusSeconds(3600));
        UUID ended = save(now.minusSeconds(3600), now.minusSeconds(60));

        assertThat(mvc.get().uri("/api/sales"))
                .hasStatusOk()
                .bodyJson().extractingPath("$[*].id").asArray()
                .contains(live.toString(), upcoming.toString())
                .doesNotContain(ended.toString());
    }

    @Test
    void getsASaleById() {
        UUID id = save(now, now.plusSeconds(3600));

        assertThat(mvc.get().uri("/api/sales/{id}", id))
                .hasStatusOk()
                .bodyJson().extractingPath("$.product.name").isEqualTo("Air Zero");
        assertThat(mvc.get().uri("/api/sales/{id}", UUID.randomUUID())).hasStatus(404);
        assertThat(mvc.get().uri("/api/sales/not-a-uuid")).hasStatus(400);
    }

    private UUID save(Instant startsAt, Instant endsAt) {
        return sales.save(new Sale(product, 10, 1, startsAt, endsAt, now)).getId();
    }

    private MvcTestResult create(UUID productId, int stock, Instant startsAt, Instant endsAt) {
        return mvc.post().uri("/api/admin/sales").header("Authorization", adminToken())
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"productId": "%s", "totalStock": %d, "perUserLimit": 1, "startsAt": "%s", "endsAt": "%s"}"""
                .formatted(productId, stock, startsAt, endsAt)).exchange();
    }
}
