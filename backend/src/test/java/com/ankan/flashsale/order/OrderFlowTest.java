package com.ankan.flashsale.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ankan.flashsale.AbstractWorkerTest;
import com.ankan.flashsale.Parallel;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.messaging.EventCodec;
import com.ankan.flashsale.common.messaging.Topics;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.outbox.OutboxRepository;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The whole path with real infrastructure: purchase, Redis, Kafka, consumer, Postgres. */
class OrderFlowTest extends AbstractWorkerTest {

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private StockService stockService;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OutboxRepository outbox;

    @Autowired
    private ReservationRecoveryJob recoveryJob;

    @Autowired
    private EventCodec codec;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private MockMvcTester mvc;

    private UUID user;

    @BeforeEach
    void setUp() {
        user = createUser();
    }

    @Test
    void thousandParallelBuyersCreateExactlyHundredOrders() throws Exception {
        UUID saleId = openSale(100, 1);
        List<UUID> buyers = createUsers(1_000);

        List<Boolean> accepted = Parallel.run(1_000, i -> {
            try {
                admit(saleId, buyers.get(i));
                purchaseService.purchase(saleId, buyers.get(i), UUID.randomUUID());
                return true;
            } catch (ApiException ex) {
                return false;
            }
        });

        assertThat(accepted.stream().filter(a -> a)).hasSize(100);
        assertThat(stockService.remaining(saleId)).hasValue(0);
        eventually(() -> assertThat(orders.countBySaleId(saleId)).isEqualTo(100));
        assertStays(() -> assertThat(orders.countBySaleId(saleId)).isEqualTo(100));
        assertThat(stockService.inFlight(saleId)).isZero();
    }

    @Test
    void tenRequestsWithOneKeyCreateOneOrder() throws Exception {
        UUID saleId = openSale(10, 5);
        UUID key = UUID.randomUUID();

        admit(saleId, user);
        Parallel.run(10, i -> purchaseService.purchase(saleId, user, key));

        eventually(() -> assertThat(orders.countBySaleId(saleId)).isEqualTo(1));
        assertStays(() -> assertThat(orders.countBySaleId(saleId)).isEqualTo(1));
        assertThat(stockService.remaining(saleId)).hasValue(9);
    }

    @Test
    void aDuplicateMessageCreatesOneOrderAndOneEvent() {
        UUID saleId = openSale(10, 5);
        Reservation reservation = reserve(saleId, user);

        send(reservation);
        send(reservation);
        Reservation later = reserve(saleId, user);
        send(later);

        Order order = awaitOrder(reservation);
        assertStays(() -> assertThat(orders.countBySaleId(saleId)).isLessThanOrEqualTo(2));
        assertThat(outbox.findByAggregateId(order.getId())).singleElement()
                .satisfies(event -> assertThat(event.getEventType()).isEqualTo("OrderCreated"));
        assertThat(order.getAmountPaise()).isEqualTo(1_299_900);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void aLateEventForAReleasedReservationCreatesNoOrder() {
        UUID saleId = openSale(1, 1);
        Reservation released = reserve(saleId, user);
        stockService.releaseIfUnclaimed(released);
        // Someone else buys the unit, and only then does the first event arrive.
        Reservation resold = reserve(saleId, createUser());
        send(released);
        send(resold);

        awaitOrder(resold);

        assertStays(() -> assertThat(orders.countBySaleId(saleId)).isEqualTo(1));
    }

    @Test
    void anEventThatCanNeverBecomeAnOrderReturnsItsUnit() {
        UUID saleId = openSale(1, 1);
        Reservation forDeletedUser = reserve(saleId, UUID.randomUUID());

        send(forDeletedUser);

        eventually(() -> assertThat(stockService.remaining(saleId)).hasValue(1));
        assertThat(orders.countBySaleId(saleId)).isZero();
    }

    @Test
    void aDeadLetterDoesNotReturnAUnitThatHasAnOrder() {
        UUID saleId = openSale(1, 1);
        Reservation reservation = reserve(saleId, user);
        send(reservation);
        awaitOrder(reservation);

        kafka.send(Topics.RESERVATIONS_CREATED + Topics.DLT_SUFFIX, encode(reservation)).join();

        assertStays(() -> assertThat(stockService.remaining(saleId)).hasValue(0));
    }

    @Test
    void aCancelledReservationCannotBecomeAnOrderLater() {
        UUID saleId = openSale(1, 1);
        ReservationCreated event = new ReservationCreated(reserve(saleId, user), 1);

        assertThat(orderService.cancelReservation(event)).isTrue();
        assertThat(orderService.create(event)).isFalse();
        assertThat(orderService.cancelReservation(event)).as("repeated after a crash").isTrue();

        assertThat(awaitOrder(event.reservation()).getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void brokenMessagesDoNotBlockTheOnesBehindThem() {
        UUID saleId = openSale(1, 1);
        Reservation reservation = reserve(saleId, user);
        String key = reservation.id().toString();

        kafka.send(Topics.RESERVATIONS_CREATED, key, "{not json").join();
        kafka.send(Topics.RESERVATIONS_CREATED, key, encode(reservation)).join();

        awaitOrder(reservation);
    }

    @Test
    void theRecoveryJobRescuesAReservationThatWasNeverPublished() {
        UUID saleId = openSale(1, 1);
        Reservation stranded = reserve(saleId, user);
        recoveryJob.run();
        assertThat(stockService.inFlight(saleId)).as("too recent to be recovered").isEqualTo(1);

        String inFlight = "sale:{" + saleId + "}:inflight";
        redis.opsForZSet().range(inFlight, 0, -1).forEach(entry -> redis.opsForZSet().add(inFlight, entry, 1));
        recoveryJob.run();

        awaitOrder(stranded);
        assertThat(stockService.inFlight(saleId)).isZero();
    }

    @Test
    void usersSeeOnlyTheirOwnOrders() {
        UUID saleId = openSale(1, 1);
        Reservation reservation = reserve(saleId, user);
        send(reservation);
        UUID orderId = awaitOrder(reservation).getId();
        String owner = bearer(user, Role.USER);
        String stranger = bearer(createUser(), Role.USER);

        assertThat(mvc.get().uri("/api/orders/me").header("Authorization", owner))
                .hasStatusOk()
                .bodyJson().extractingPath("$[0].reservationId").isEqualTo(reservation.id().toString());
        assertThat(mvc.get().uri("/api/orders/{id}", orderId).header("Authorization", owner)).hasStatusOk();
        assertThat(mvc.get().uri("/api/orders/{id}", orderId).header("Authorization", stranger)).hasStatus(404);
        assertThat(mvc.get().uri("/api/orders/me").header("Authorization", stranger)).hasStatusOk()
                .bodyText().isEqualTo("[]");
    }

    private Reservation reserve(UUID saleId, UUID userId) {
        admit(saleId, userId);
        UUID key = UUID.randomUUID();
        return new Reservation(stockService.reserve(saleId, userId, key).reservationId(), saleId, userId, key);
    }

    private String encode(Reservation reservation) {
        return codec.encode(UUID.randomUUID(), "ReservationCreated", new ReservationCreated(reservation, 1));
    }

    private void send(Reservation reservation) {
        kafka.send(Topics.RESERVATIONS_CREATED, reservation.id().toString(), encode(reservation)).join();
    }

    private Order awaitOrder(Reservation reservation) {
        return await().atMost(Duration.ofSeconds(20))
                .until(() -> orders.findByReservationId(reservation.id()), Optional::isPresent)
                .orElseThrow();
    }

    private static void eventually(Runnable assertion) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(assertion::run);
    }

    /** Gives a wrong extra effect time to appear. */
    private static void assertStays(Runnable assertion) {
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(assertion::run);
    }
}
