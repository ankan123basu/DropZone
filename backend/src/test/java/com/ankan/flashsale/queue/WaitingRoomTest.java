package com.ankan.flashsale.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.Parallel;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.inventory.ReservationResult.Outcome;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.queue.QueueStatus.State;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

class WaitingRoomTest extends AbstractIntegrationTest {

    private static final Duration ADMISSION_TTL = Duration.ofMinutes(2);

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private StockService stockService;

    @Autowired
    private MockMvcTester mvc;

    private final UUID saleId = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final Instant now = Instant.now();

    @Test
    void admitsInBatchesInTheOrderOfJoining() throws Exception {
        openSale(10);
        WaitingRoom room = room(2, Duration.ofMillis(100), ADMISSION_TTL);
        List<UUID> users = joinInOrder(room, 5);
        assertThat(positions(room, users)).containsExactly(1L, 2L, 3L, 4L, 5L);

        assertThat(room.admitNextBatch(saleId)).isEqualTo(2);

        assertThat(positions(room, users)).containsExactly(null, null, 1L, 2L, 3L);
        assertThat(room.status(saleId, users.getFirst()).state()).isEqualTo(State.ADMITTED);
        assertThat(room.status(saleId, users.getFirst()).admittedUntil())
                .isCloseTo(Instant.now().plus(ADMISSION_TTL), within(20, ChronoUnit.SECONDS));

        Thread.sleep(150);
        assertThat(room.admitNextBatch(saleId)).isEqualTo(2);
        assertThat(positions(room, users)).containsExactly(null, null, null, null, 1L);
    }

    @Test
    void joiningAgainKeepsThePlace() {
        openSale(10);
        WaitingRoom room = room(1, Duration.ofSeconds(1), ADMISSION_TTL);
        List<UUID> users = joinInOrder(room, 3);

        assertThat(room.join(saleId, users.getFirst()).position()).isEqualTo(1);

        assertThat(positions(room, users)).containsExactly(1L, 2L, 3L);
    }

    @Test
    void severalWorkersDoNotAdmitFasterThanOne() throws Exception {
        openSale(100);
        WaitingRoom room = room(5, Duration.ofSeconds(30), ADMISSION_TTL);
        joinInOrder(room, 50);

        List<Long> admitted = Parallel.run(8, i -> room.admitNextBatch(saleId));

        assertThat(admitted.stream().mapToLong(Long::longValue).sum()).isEqualTo(5);
    }

    @Test
    void onlyAdmittedUsersCanBuy() {
        openSale(10);
        WaitingRoom room = room(1, Duration.ofSeconds(30), ADMISSION_TTL);
        List<UUID> users = joinInOrder(room, 2);
        room.admitNextBatch(saleId);

        assertThat(reserve(users.get(0))).isEqualTo(Outcome.RESERVED);
        assertThat(reserve(users.get(1))).as("still waiting").isEqualTo(Outcome.NOT_ADMITTED);
        assertThat(reserve(user)).as("never joined").isEqualTo(Outcome.NOT_ADMITTED);

        assertThat(stockService.remaining(saleId)).hasValue(9);
    }

    @Test
    void anExpiredAdmissionNoLongerBuysAndTheUserCanJoinAgain() throws Exception {
        openSale(10);
        WaitingRoom room = room(1, Duration.ofMillis(100), Duration.ofMillis(50));
        room.join(saleId, user);
        room.admitNextBatch(saleId);
        Thread.sleep(150);

        assertThat(reserve(user)).isEqualTo(Outcome.NOT_ADMITTED);
        assertThat(room.status(saleId, user).state()).isEqualTo(State.NOT_QUEUED);
        assertThat(room.join(saleId, user).position()).isEqualTo(1);
    }

    @Test
    void theQueueStopsWhileTheSaleIsSoldOut() {
        openSale(0);
        WaitingRoom room = room(5, Duration.ofSeconds(1), ADMISSION_TTL);
        assertThat(room.join(saleId, user)).isEqualTo(new QueueStatus(State.WAITING, 1L, null, true));

        assertThat(room.admitNextBatch(saleId)).isZero();
        redis.opsForValue().increment("sale:{" + saleId + "}:stock");

        assertThat(room.admitNextBatch(saleId)).isEqualTo(1);
    }

    @Test
    void peopleCanQueueBeforeTheStartButAreAdmittedOnlyAfterIt() {
        warmUp(10, now.plusSeconds(30), now.plusSeconds(600));
        WaitingRoom room = room(5, Duration.ofSeconds(1), ADMISSION_TTL);

        assertThat(room.join(saleId, user).state()).isEqualTo(State.WAITING);

        assertThat(room.admitNextBatch(saleId)).isZero();
    }

    @Test
    void theApiReportsThePlaceAndRefusesBuyersWhoAreNotAdmitted() {
        openSale(10);
        String token = bearer(user, Role.USER);

        assertThat(mvc.get().uri("/api/sales/{id}/queue/status", saleId).header("Authorization", token))
                .hasStatusOk().bodyJson().extractingPath("$.state").isEqualTo("NOT_QUEUED");
        assertThat(mvc.post().uri("/api/sales/{id}/queue", saleId).header("Authorization", token))
                .hasStatusOk().bodyJson().extractingPath("$.position").isEqualTo(1);
        assertThat(mvc.post().uri("/api/sales/{id}/purchase", saleId).header("Authorization", token)
                .header("Idempotency-Key", UUID.randomUUID()))
                .hasStatus(403).bodyJson().extractingPath("$.code").isEqualTo("NOT_ADMITTED");
        assertThat(mvc.post().uri("/api/sales/{id}/queue", UUID.randomUUID()).header("Authorization", token))
                .hasStatus(409).bodyJson().extractingPath("$.code").isEqualTo("SALE_NOT_ACTIVE");
        assertThat(mvc.post().uri("/api/sales/{id}/queue", saleId)).hasStatus(401);
    }

    @Test
    void everyKeyExpires() {
        openSale(10);
        WaitingRoom room = room(1, Duration.ofSeconds(30), ADMISSION_TTL);
        joinInOrder(room, 2);
        room.admitNextBatch(saleId);

        assertThat(redis.keys("sale:{" + saleId + "}:*")).hasSize(5)
                .allSatisfy(key -> assertThat(redis.getExpire(key)).as(key).isNotNegative());
    }

    private WaitingRoom room(int batchSize, Duration interval, Duration admissionTtl) {
        return new WaitingRoom(redis, new WaitingRoomProperties(batchSize, interval, admissionTtl));
    }

    private void openSale(int stock) {
        warmUp(stock, now.minusSeconds(60), now.plusSeconds(600));
    }

    private void warmUp(int stock, Instant startsAt, Instant endsAt) {
        stockService.warmUp(saleId, stock, 1, startsAt, endsAt, endsAt.plusSeconds(600));
    }

    private List<UUID> joinInOrder(WaitingRoom room, int count) {
        return IntStream.range(0, count).mapToObj(i -> UUID.randomUUID())
                .peek(id -> room.join(saleId, id)).toList();
    }

    private List<Long> positions(WaitingRoom room, List<UUID> users) {
        return users.stream().map(id -> room.status(saleId, id).position()).toList();
    }

    private Outcome reserve(UUID userId) {
        return stockService.reserve(saleId, userId, UUID.randomUUID()).outcome();
    }
}
