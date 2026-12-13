package com.ankan.flashsale.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ankan.flashsale.AbstractWorkerTest;
import com.ankan.flashsale.Parallel;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.messaging.Topics;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.ReservationResult;
import com.ankan.flashsale.inventory.ReservationResult.Outcome;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.order.Order;
import com.ankan.flashsale.order.OrderProperties;
import com.ankan.flashsale.order.OrderRepository;
import com.ankan.flashsale.order.OrderService;
import com.ankan.flashsale.order.OrderStatus;
import com.ankan.flashsale.order.ReservationCreated;
import com.ankan.flashsale.outbox.Outbox;
import com.ankan.flashsale.outbox.OutboxEvent;
import com.ankan.flashsale.outbox.OutboxRelay;
import com.ankan.flashsale.outbox.OutboxRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

class PaymentFlowTest extends AbstractWorkerTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository payments;

    @Autowired
    private OrderExpiryJob expiryJob;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private OutboxRepository outbox;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private StockService stockService;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private Outbox outboxWriter;

    @Autowired
    private Clock clock;

    @Autowired
    private TransactionTemplate transaction;

    private UUID user;
    private UUID saleId;

    @BeforeEach
    void setUp() {
        user = createUser();
        saleId = openSale(5, 1);
    }

    @Test
    void payingMarksTheOrderPaidAndRecordsAnEvent() {
        Order order = unpaidOrder(user);

        MvcTestResult result = pay(order, user, UUID.randomUUID());

        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.orderStatus").isEqualTo("PAID");
        assertThat(status(order)).isEqualTo(OrderStatus.PAID);
        assertThat(eventTypes(order)).containsExactlyInAnyOrder("OrderCreated", "OrderPaid");
    }

    @Test
    void aRetryGetsTheSamePaymentAndANewAttemptIsRefused() throws Exception {
        Order order = unpaidOrder(user);
        UUID key = UUID.randomUUID();

        String first = pay(order, user, key).getResponse().getContentAsString();

        assertThat(pay(order, user, key)).hasStatusOk().bodyText().isEqualTo(first);
        assertProblem(pay(order, user, UUID.randomUUID()), 409, "ORDER_ALREADY_PAID");
    }

    @Test
    void tenSimultaneousPaymentsChargeOnce() throws Exception {
        Order order = unpaidOrder(user);

        List<Boolean> charged = Parallel.run(10, i -> succeeds(() ->
                paymentService.pay(order.getId(), user, UUID.randomUUID())));

        assertThat(charged).containsOnlyOnce(true);
        assertThat(eventTypes(order)).containsOnlyOnce("OrderPaid");
    }

    @Test
    void simultaneousRetriesWithOneKeyAllGetTheOnePayment() throws Exception {
        Order order = unpaidOrder(user);
        UUID key = UUID.randomUUID();

        List<UUID> ids = Parallel.run(10, i -> paymentService.pay(order.getId(), user, key).paymentId());

        assertThat(ids).hasSize(10).containsOnly(payments.findByOrderId(order.getId()).orElseThrow().getId());
    }

    @Test
    void usersCanPayOnlyTheirOwnOrdersAndMayShareAKey() {
        UUID other = createUser();
        Order mine = unpaidOrder(user);
        Order theirs = unpaidOrder(other);
        UUID sharedKey = UUID.randomUUID();

        assertProblem(pay(mine, other, sharedKey), 404, "NOT_FOUND");
        assertThat(pay(mine, user, sharedKey)).hasStatusOk();
        assertThat(pay(theirs, other, sharedKey)).hasStatusOk();
    }

    @Test
    void theDeadlineCountsEvenBeforeTheExpiryJobRuns() {
        Order order = unpaidOrder(user);
        makeOverdue(order);

        assertProblem(pay(order, user, UUID.randomUUID()), 409, "ORDER_EXPIRED");

        assertThat(payments.findByOrderId(order.getId())).isEmpty();
    }

    @Test
    void anExpiredOrderReturnsItsUnitExactlyOnce() {
        Order order = unpaidOrder(user);
        makeOverdue(order);
        assertThat(stockService.remaining(saleId)).hasValue(4);

        expiryJob.run();
        expiryJob.run();
        relay.run();

        assertThat(status(order)).isEqualTo(OrderStatus.EXPIRED);
        assertThat(eventTypes(order)).containsOnlyOnce("OrderExpired");
        awaitStock(5);

        // The relay delivers at least once, so the same event can arrive again.
        OutboxEvent event = outbox.findByAggregateId(order.getId()).stream()
                .filter(e -> e.getEventType().equals("OrderExpired")).findFirst().orElseThrow();
        kafka.send(Topics.ORDERS_EVENTS, order.getId().toString(), event.getPayload()).join();
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(stockService.remaining(saleId)).hasValue(5));

        assertThat(reserve(user).outcome()).as("the per-user limit is free again").isEqualTo(Outcome.RESERVED);
        assertProblem(pay(order, user, UUID.randomUUID()), 409, "ORDER_EXPIRED");
    }

    @Test
    void paidAndRecentOrdersDoNotExpire() {
        Order recent = unpaidOrder(user);
        UUID other = createUser();
        Order paid = unpaidOrder(other);
        pay(paid, other, UUID.randomUUID());
        makeOverdue(paid);

        expiryJob.run();

        assertThat(status(recent)).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(status(paid)).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void anOrderIsNeverBothPaidAndExpired() throws Exception {
        UUID bigSale = openSale(40, 40);
        // With this longer limit the deadline does not stop the payment, so only the row lock decides the race.
        var properties = new OrderProperties(Duration.ofDays(1), Duration.ofHours(1));
        var lenient = new LenientPayments(properties);
        for (int i = 0; i < 40; i++) {
            Order order = unpaidOrder(bigSale, user);
            makeOverdue(order);

            List<Boolean> paid = Parallel.run(2, task -> {
                if (task == 0) {
                    return lenient.pay(order);
                }
                expiryJob.run();
                return false;
            });
            expiryJob.run();

            assertThat(status(order)).isEqualTo(paid.getFirst() ? OrderStatus.PAID : OrderStatus.EXPIRED);
            assertThat(payments.findByOrderId(order.getId()).isPresent()).isEqualTo(paid.getFirst());
            assertThat(eventTypes(order)).hasSize(2)
                    .contains(paid.getFirst() ? "OrderPaid" : "OrderExpired");
        }
    }

    /** The real service with a longer deadline. It is not a Spring bean, so the test opens the transaction. */
    private final class LenientPayments {
        private final PaymentService service;

        LenientPayments(OrderProperties properties) {
            service = new PaymentService(orders, payments, outboxWriter, properties, clock);
        }

        boolean pay(Order order) {
            return succeeds(() -> transaction.execute(status ->
                    service.pay(order.getId(), order.getUserId(), UUID.randomUUID())));
        }
    }

    private Order unpaidOrder(UUID userId) {
        return unpaidOrder(saleId, userId);
    }

    private Order unpaidOrder(UUID sale, UUID userId) {
        UUID key = UUID.randomUUID();
        admit(sale, userId);
        UUID id = stockService.reserve(sale, userId, key).reservationId();
        Reservation reservation = new Reservation(id, sale, userId, key);
        stockService.claim(reservation);
        orderService.create(new ReservationCreated(reservation, 1));
        return orders.findByReservationId(id).orElseThrow();
    }

    private ReservationResult reserve(UUID userId) {
        return stockService.reserve(saleId, userId, UUID.randomUUID());
    }

    private void makeOverdue(Order order) {
        jdbc.sql("UPDATE orders SET created_at = created_at - INTERVAL '11 minutes' WHERE id = :id")
                .param("id", order.getId()).update();
    }

    private OrderStatus status(Order order) {
        return orders.findById(order.getId()).orElseThrow().getStatus();
    }

    private List<String> eventTypes(Order order) {
        return outbox.findByAggregateId(order.getId()).stream().map(OutboxEvent::getEventType).toList();
    }

    private void awaitStock(int expected) {
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(stockService.remaining(saleId)).hasValue(expected));
    }

    private MvcTestResult pay(Order order, UUID userId, UUID key) {
        return mvc.post().uri("/api/orders/{id}/pay", order.getId())
                .header("Authorization", bearer(userId, Role.USER))
                .header("Idempotency-Key", key)
                .exchange();
    }

    private static boolean succeeds(Runnable action) {
        try {
            action.run();
            return true;
        } catch (ApiException ex) {
            return false;
        }
    }

    private static void assertProblem(MvcTestResult result, int status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
