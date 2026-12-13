package com.ankan.flashsale.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ankan.flashsale.AbstractWorkerTest;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.SaleKeys;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.order.OrderRepository;
import com.ankan.flashsale.order.OrderService;
import com.ankan.flashsale.order.PurchaseService;
import com.ankan.flashsale.order.ReservationCreated;
import com.ankan.flashsale.reconciliation.SaleCheck.Result;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Other tests leave sales behind, so everything here looks only at the sale of the test. */
class ReconciliationTest extends AbstractWorkerTest {

    @Autowired
    private ReconciliationService reconciliation;

    @Autowired
    private ReconciliationJob job;

    @Autowired
    private StockService stockService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MockMvcTester mvc;

    private UUID saleId;
    private SaleKeys keys;

    @BeforeEach
    void setUp() {
        saleId = openSale(10, 1);
        keys = new SaleKeys(saleId);
    }

    @Test
    void addsUpStockReservationsAndActiveOrders() {
        reserve();
        order();
        UUID expired = order();
        // Expired, and its unit is back on sale
        jdbc.sql("UPDATE orders SET status = 'EXPIRED' WHERE reservation_id = ?").param(expired).update();
        redis.opsForValue().increment(keys.stock());

        SaleCheck check = check();

        assertThat(check.result()).isEqualTo(Result.BALANCED);
        assertThat(check.stock()).isEqualTo(8);
        assertThat(check.inFlight()).isEqualTo(1);
        assertThat(check.activeOrders()).isEqualTo(1);
    }

    @Test
    void reportsAnOversell() {
        order();
        redis.opsForValue().increment(keys.stock(), 2);

        assertThat(check().result()).isEqualTo(Result.OVERSOLD);
        assertThat(check().difference()).isEqualTo(2);
    }

    @Test
    void reportsMissingUnits() {
        redis.opsForValue().decrement(keys.stock());

        assertThat(check().result()).isEqualTo(Result.MISSING_UNITS);
        assertThat(check().difference()).isEqualTo(-1);
    }

    @Test
    void reportsAnOpenSaleThatRedisHasLost() {
        redis.delete(List.of(keys.config(), keys.stock()));

        assertThat(check().result()).isEqualTo(Result.NOT_IN_REDIS);

        jdbc.sql("UPDATE sales SET status = 'ENDED' WHERE id = ?").param(saleId).update();
        assertThat(find()).isEmpty();
    }

    @Test
    void aUnitInTheMiddleOfProcessingIsNotAProblem() throws Exception {
        Reservation reservation = reserve();
        stockService.claim(reservation);
        // Now the unit is in neither store, until the order is saved.
        Thread worker = Thread.ofVirtual().start(() -> {
            sleep(Duration.ofMillis(300));
            orderService.create(new ReservationCreated(reservation, 1));
        });

        assertThat(check().result()).isEqualTo(Result.BALANCED);
        worker.join();
    }

    @Test
    void theJobRaisesTheAlarmOnlyWhenAProblemStays() {
        redis.opsForValue().increment(keys.stock());
        job.run();
        assertThat(isConfirmed()).isFalse();
        job.run();
        assertThat(isConfirmed()).isTrue();

        redis.opsForValue().decrement(keys.stock());
        job.run();
        assertThat(isConfirmed()).isFalse();
    }

    @Test
    void staysBalancedDuringARush() {
        List<UUID> buyers = createUsers(10);
        admit(saleId, buyers.toArray(UUID[]::new));
        for (UUID buyer : buyers) {
            purchaseService.purchase(saleId, buyer, UUID.randomUUID());
            assertThat(check().result()).isEqualTo(Result.BALANCED);
        }
        await().atMost(Duration.ofSeconds(30)).until(() -> orders.countBySaleId(saleId) == 10);
        assertThat(check().activeOrders()).isEqualTo(10);
    }

    @Test
    void onlyAdminsSeeTheReport() {
        assertThat(mvc.get().uri("/api/admin/reconciliation")
                .header("Authorization", bearer(UUID.randomUUID(), Role.USER))).hasStatus(403);
        assertThat(mvc.get().uri("/api/admin/reconciliation").header("Authorization", adminToken()))
                .hasStatusOk()
                .bodyJson().extractingPath("$.sales[*].saleId").asArray().contains(saleId.toString());
    }

    private SaleCheck check() {
        return find().orElseThrow();
    }

    private Optional<SaleCheck> find() {
        return reconciliation.check().stream().filter(check -> check.saleId().equals(saleId)).findFirst();
    }

    private boolean isConfirmed() {
        return job.confirmed().stream().anyMatch(check -> check.saleId().equals(saleId));
    }

    private Reservation reserve() {
        UUID user = createUser();
        UUID key = UUID.randomUUID();
        admit(saleId, user);
        return new Reservation(stockService.reserve(saleId, user, key).reservationId(), saleId, user, key);
    }

    /** Returns the reservation ID. */
    private UUID order() {
        Reservation reservation = reserve();
        stockService.claim(reservation);
        orderService.create(new ReservationCreated(reservation, 1));
        return reservation.id();
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
