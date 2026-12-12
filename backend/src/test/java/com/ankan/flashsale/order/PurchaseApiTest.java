package com.ankan.flashsale.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.StockService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class PurchaseApiTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private StockService stockService;

    @MockitoBean
    private ReservationEventPublisher publisher;

    private final UUID saleId = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();

    @Test
    void thousandParallelBuyersGetExactlyTheHundredUnitsInStock() throws Exception {
        openSale(100, 1);

        List<String> outcomes = inParallel(1_000, i -> attempt(UUID.randomUUID(), UUID.randomUUID()));

        assertThat(countByOutcome(outcomes)).containsOnly(
                Map.entry("ACCEPTED", 100L), Map.entry("SOLD_OUT", 900L));
        assertThat(stockService.remaining(saleId)).hasValue(0);
        assertThat(stockService.inFlight(saleId)).isEqualTo(100);

        var events = ArgumentCaptor.forClass(ReservationCreated.class);
        verify(publisher, times(100)).publish(events.capture());
        assertThat(events.getAllValues()).extracting(e -> e.reservation().id()).doesNotHaveDuplicates();
    }

    @Test
    void parallelRetriesWithOneKeyMakeOneReservation() throws Exception {
        openSale(100, 5);
        UUID key = UUID.randomUUID();

        List<UUID> ids = inParallel(10, i -> purchaseService.purchase(saleId, user, key).reservationId());

        assertThat(ids).hasSize(10).containsOnly(ids.getFirst());
        assertThat(stockService.remaining(saleId)).hasValue(99);
        // Events may repeat, because a retry cannot know whether the first one was sent. They must all be the same.
        var events = ArgumentCaptor.forClass(ReservationCreated.class);
        verify(publisher, atLeastOnce()).publish(events.capture());
        assertThat(events.getAllValues()).extracting(e -> e.reservation().id()).containsOnly(ids.getFirst());
    }

    @Test
    void oneUserCannotBeatTheLimitWithParallelRequests() throws Exception {
        openSale(100, 2);

        List<String> outcomes = inParallel(50, i -> attempt(user, UUID.randomUUID()));

        assertThat(countByOutcome(outcomes)).containsOnly(
                Map.entry("ACCEPTED", 2L), Map.entry("LIMIT_REACHED", 48L));
        assertThat(stockService.remaining(saleId)).hasValue(98);
    }

    @Test
    void returnsAcceptedThenTheRightErrorCodes() {
        openSale(1, 1);

        MvcTestResult accepted = post(user, UUID.randomUUID().toString());
        assertThat(accepted).hasStatus(202).bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        assertProblem(post(user, UUID.randomUUID().toString()), 409, "LIMIT_REACHED");
        assertProblem(post(UUID.randomUUID(), UUID.randomUUID().toString()), 409, "SOLD_OUT");
    }

    @Test
    void requiresAValidIdempotencyKey() {
        openSale(1, 1);

        assertProblem(post(user, "not-a-uuid"), 400, "BAD_REQUEST");
        assertThat(mvc.post().uri("/api/sales/{id}/purchase", saleId)
                .header("Authorization", bearer(user, Role.USER))).hasStatus(400);
        assertThat(stockService.remaining(saleId)).hasValue(1);
    }

    @Test
    void aFailedPublishReturnsTheUnitAndTheSameKeyCanRetry() {
        openSale(1, 1);
        String key = UUID.randomUUID().toString();
        doThrow(new IllegalStateException("broker down")).when(publisher).publish(any());

        assertProblem(post(user, key), 503, "SERVICE_UNAVAILABLE");
        assertThat(stockService.remaining(saleId)).hasValue(1);
        assertThat(stockService.inFlight(saleId)).isZero();

        doNothing().when(publisher).publish(any());
        assertThat(post(user, key)).hasStatus(202);
        assertThat(stockService.remaining(saleId)).hasValue(0);
    }

    @Test
    void aRetryPublishesTheEventThatATimedOutRequestNeverSent() {
        openSale(1, 1);
        UUID key = UUID.randomUUID();
        // Redis made the reservation, but the app gave up waiting and never published anything.
        UUID stranded = stockService.reserve(saleId, user, key).reservationId();

        assertThat(purchaseService.purchase(saleId, user, key).reservationId()).isEqualTo(stranded);

        var event = ArgumentCaptor.forClass(ReservationCreated.class);
        verify(publisher).publish(event.capture());
        assertThat(event.getValue().reservation()).isEqualTo(new Reservation(stranded, saleId, user, key));
    }

    @Test
    void aPublishThatTimedOutButArrivedIsStillASuccess() {
        openSale(1, 1);
        doAnswer(call -> {
            // The event reached Kafka and the worker claimed it, but the API never saw the acknowledgement.
            stockService.claim(call.getArgument(0, ReservationCreated.class).reservation());
            throw new IllegalStateException("timed out");
        }).when(publisher).publish(any());

        assertThat(post(user, UUID.randomUUID().toString())).hasStatus(202);

        assertThat(stockService.remaining(saleId)).hasValue(0);
    }

    @Test
    void aFailedRepublishKeepsTheUnitReserved() {
        openSale(1, 1);
        UUID key = UUID.randomUUID();
        stockService.reserve(saleId, user, key);
        doThrow(new IllegalStateException("broker down")).when(publisher).publish(any());

        assertProblem(post(user, key.toString()), 503, "SERVICE_UNAVAILABLE");

        assertThat(stockService.remaining(saleId)).hasValue(0);
    }

    private void openSale(int stock, int limit) {
        Instant now = Instant.now();
        stockService.warmUp(
                saleId, stock, limit, now.minusSeconds(60), now.plusSeconds(600), now.plusSeconds(1200));
    }

    private String attempt(UUID userId, UUID key) {
        try {
            purchaseService.purchase(saleId, userId, key);
            return "ACCEPTED";
        } catch (ApiException ex) {
            return ex.code().name();
        }
    }

    private static Map<String, Long> countByOutcome(List<String> outcomes) {
        return outcomes.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    /** Runs all tasks at once: each waits at the latch until every thread is ready. */
    private static <T> List<T> inParallel(int tasks, IntFunction<T> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = IntStream.range(0, tasks)
                    .mapToObj(i -> executor.submit((Callable<T>) () -> {
                        ready.countDown();
                        go.await();
                        return task.apply(i);
                    }))
                    .toList();
            ready.await();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private MvcTestResult post(UUID userId, String key) {
        return mvc.post().uri("/api/sales/{id}/purchase", saleId)
                .header("Authorization", bearer(userId, Role.USER))
                .header(PurchaseController.IDEMPOTENCY_HEADER, key)
                .exchange();
    }

    private static void assertProblem(MvcTestResult result, int status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
