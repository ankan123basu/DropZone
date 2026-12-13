package com.ankan.flashsale.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ankan.flashsale.AbstractWorkerTest;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.inventory.ReservationResult.Outcome;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.queue.WaitingRoom;
import com.ankan.flashsale.sale.SaleService;
import com.ankan.flashsale.sale.SaleStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The endpoints behind the admin page and the live dashboard. */
class AdminDemoToolsTest extends AbstractWorkerTest {

    @Autowired
    private SaleStatsService statsService;

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private StockService stockService;

    @Autowired
    private WaitingRoom waitingRoom;

    @Autowired
    private SaleService saleService;

    @Autowired
    private MockMvcTester mvc;

    @Test
    void statsShowStockQueueAndOrders() {
        UUID saleId = openSale(10, 1);
        UUID buyer = createUser();
        admit(saleId, buyer);
        waitingRoom.join(saleId, UUID.randomUUID());
        purchaseService.purchase(saleId, buyer, UUID.randomUUID());

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(stats(saleId).orders()).isEqualTo(Map.of(OrderStatus.PENDING_PAYMENT, 1L)));

        SaleStats.Entry stats = stats(saleId);
        assertThat(stats.stock()).isEqualTo(9);
        assertThat(stats.reserved()).isEqualTo(1);
        assertThat(stats.inFlight()).isZero();
        assertThat(stats.waiting()).isEqualTo(1);
        assertThat(stats.admitted()).isEqualTo(1);
    }

    @Test
    void aReleasedUnitStillCountsAsReserved() {
        UUID saleId = openSale(10, 1);
        UUID buyer = createUser();
        admit(saleId, buyer);
        UUID reservation = stockService.reserve(saleId, buyer, UUID.randomUUID()).reservationId();
        stockService.release(saleId, buyer, reservation);

        assertThat(stats(saleId).stock()).isEqualTo(10);
        assertThat(stats(saleId).reserved()).isEqualTo(1);
    }

    @Test
    void resettingClosesTheSaleAndOpensAFreshCopy() {
        UUID saleId = openSale(10, 1);
        UUID buyer = createUser();
        admit(saleId, buyer);
        stockService.reserve(saleId, createUser(), UUID.randomUUID());

        var fresh = saleService.reset(saleId);

        assertThat(fresh.id()).isNotEqualTo(saleId);
        assertThat(fresh.totalStock()).isEqualTo(10);
        assertThat(fresh.status()).isEqualTo(SaleStatus.SCHEDULED);
        assertThat(fresh.startsAt()).isAfter(Instant.now());
        assertThat(Duration.between(fresh.startsAt(), fresh.endsAt())).isEqualTo(Duration.ofSeconds(3660));
        assertThat(saleService.get(saleId).status()).isEqualTo(SaleStatus.ENDED);
        assertThat(stockService.reserve(saleId, buyer, UUID.randomUUID()).outcome())
                .isEqualTo(Outcome.SALE_NOT_ACTIVE);
        assertThat(saleService.findLiveAndUpcoming()).extracting("id").contains(fresh.id()).doesNotContain(saleId);

        assertThat(mvc.post().uri("/api/admin/sales/{id}/reset", fresh.id()).header("Authorization", adminToken()))
                .as("not started yet").hasStatus(409);
    }

    @Test
    void onlyAdminsMayUseThem() {
        String user = bearer(UUID.randomUUID(), Role.USER);

        assertThat(mvc.get().uri("/api/admin/stats").header("Authorization", user)).hasStatus(403);
        assertThat(mvc.post().uri("/api/admin/sales/{id}/reset", UUID.randomUUID()).header("Authorization", user))
                .hasStatus(403);
        assertThat(mvc.get().uri("/api/admin/stats").header("Authorization", adminToken())).hasStatusOk();
    }

    private SaleStats.Entry stats(UUID saleId) {
        return statsService.current().sales().stream()
                .filter(sale -> sale.saleId().equals(saleId)).findFirst().orElseThrow();
    }
}
