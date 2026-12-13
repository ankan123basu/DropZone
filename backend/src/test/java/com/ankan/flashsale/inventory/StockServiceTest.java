package com.ankan.flashsale.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.inventory.ReservationResult.Outcome;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Runs the Lua scripts against a real Redis. */
class StockServiceTest extends AbstractIntegrationTest {

    @Autowired
    private StockService stockService;

    @Autowired
    private StringRedisTemplate redis;

    private final UUID saleId = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final Instant now = Instant.now();

    @Test
    void warmingUpAgainDoesNotRefillAHalfSoldSale() {
        assertThat(openSale(2, 1)).isTrue();
        reserve(user);

        assertThat(openSale(2, 1)).isFalse();

        assertThat(stockService.remaining(saleId)).hasValue(1);
    }

    @Test
    void sellsUntilStockRunsOut() {
        openSale(1, 1);

        assertThat(reserve(user).outcome()).isEqualTo(Outcome.RESERVED);
        assertThat(reserve(UUID.randomUUID()).outcome()).isEqualTo(Outcome.SOLD_OUT);

        assertThat(stockService.remaining(saleId)).hasValue(0);
        assertThat(stockService.inFlight(saleId)).isEqualTo(1);
    }

    @Test
    void enforcesThePerUserLimit() {
        openSale(10, 2);

        assertThat(reserve(user).outcome()).isEqualTo(Outcome.RESERVED);
        assertThat(reserve(user).outcome()).isEqualTo(Outcome.RESERVED);
        assertThat(reserve(user).outcome()).isEqualTo(Outcome.LIMIT_REACHED);
        assertThat(reserve(UUID.randomUUID()).outcome()).isEqualTo(Outcome.RESERVED);
    }

    @Test
    void sellsOnlyInsideTheSaleWindow() {
        warmUp(10, 1, now.plusSeconds(60), now.plusSeconds(120));
        assertThat(reserve(user).outcome()).isEqualTo(Outcome.SALE_NOT_ACTIVE);

        UUID ended = UUID.randomUUID();
        stockService.warmUp(ended, 10, 1, now.minusSeconds(60), now.minusSeconds(1), now.plusSeconds(600));
        assertThat(stockService.reserve(ended, user, UUID.randomUUID()).outcome()).isEqualTo(Outcome.SALE_NOT_ACTIVE);

        assertThat(stockService.reserve(UUID.randomUUID(), user, UUID.randomUUID()).outcome())
                .as("unknown sale").isEqualTo(Outcome.SALE_NOT_ACTIVE);
    }

    @Test
    void aRetryGetsItsReservationEvenAfterTheSaleSoldOut() {
        openSale(1, 1);
        UUID key = UUID.randomUUID();
        ReservationResult first = stockService.reserve(saleId, user, key);

        ReservationResult retry = stockService.reserve(saleId, user, key);

        assertThat(retry).isEqualTo(new ReservationResult(Outcome.REPLAYED_IN_FLIGHT, first.reservationId()));
    }

    @Test
    void aRetryIsNotInFlightOnceItsReservationIsClaimed() {
        openSale(1, 1);
        UUID key = UUID.randomUUID();
        UUID id = stockService.reserve(saleId, user, key).reservationId();
        stockService.claim(new Reservation(id, saleId, user, key));

        assertThat(stockService.reserve(saleId, user, key).outcome()).isEqualTo(Outcome.REPLAYED);
    }

    @Test
    void anotherUsersIdempotencyKeyDoesNotReturnTheirReservation() {
        openSale(10, 1);
        UUID sharedKey = UUID.randomUUID();
        ReservationResult mine = stockService.reserve(saleId, user, sharedKey);

        UUID other = UUID.randomUUID();
        admit(saleId, other);

        ReservationResult theirs = stockService.reserve(saleId, other, sharedKey);

        assertThat(theirs.outcome()).isEqualTo(Outcome.RESERVED);
        assertThat(theirs.reservationId()).isNotEqualTo(mine.reservationId());
    }

    @Test
    void releasesAUnitExactlyOnce() {
        openSale(1, 1);
        UUID key = UUID.randomUUID();
        UUID id = stockService.reserve(saleId, user, key).reservationId();
        Reservation reservation = new Reservation(id, saleId, user, key);

        assertThat(stockService.release(reservation)).isEqualTo(ReleaseResult.RELEASED);
        assertThat(stockService.release(reservation)).isEqualTo(ReleaseResult.ALREADY_RELEASED);

        assertThat(stockService.remaining(saleId)).hasValue(1);
        assertThat(stockService.inFlight(saleId)).isZero();
    }

    @Test
    void aClaimedReservationCannotBeReleasedByTheApi() {
        openSale(1, 1);
        Reservation reservation = reserveFor(user);

        assertThat(stockService.claim(reservation)).isTrue();

        assertThat(stockService.releaseIfUnclaimed(reservation)).isEqualTo(ReleaseResult.CLAIMED);
        assertThat(stockService.remaining(saleId)).hasValue(0);
        assertThat(stockService.claim(reservation)).as("redelivered event").isTrue();
    }

    @Test
    void aReleasedReservationCannotBeClaimed() {
        openSale(1, 1);
        Reservation reservation = reserveFor(user);

        assertThat(stockService.releaseIfUnclaimed(reservation)).isEqualTo(ReleaseResult.RELEASED);

        assertThat(stockService.claim(reservation)).isFalse();
    }

    @Test
    void exactlyOneSideWinsWhenClaimAndReleaseRace() throws Exception {
        openSale(200, 200);
        for (int i = 0; i < 200; i++) {
            Reservation reservation = reserveFor(user);
            int before = stockService.remaining(saleId).orElseThrow();
            var claim = CompletableFuture.supplyAsync(() -> stockService.claim(reservation));
            var release = CompletableFuture.supplyAsync(() -> stockService.releaseIfUnclaimed(reservation));

            boolean claimed = claim.get();

            assertThat(release.get()).isEqualTo(claimed ? ReleaseResult.CLAIMED : ReleaseResult.RELEASED);
            assertThat(stockService.remaining(saleId)).hasValue(claimed ? before : before + 1);
        }
    }

    @Test
    void findsOldUnclaimedReservations() {
        openSale(5, 5);
        Reservation stuck = reserveFor(user);
        stockService.claim(reserveFor(user));

        assertThat(stockService.unclaimedSince(saleId, now.plusSeconds(60), 10)).containsExactly(stuck);
        assertThat(stockService.unclaimedSince(saleId, now.minusSeconds(60), 10)).isEmpty();
    }

    @Test
    void postponingRecoveryHidesAReservationButNeverRevivesAClaimedOne() {
        openSale(5, 5);
        Reservation waiting = reserveFor(user);
        Reservation claimed = reserveFor(user);
        stockService.claim(claimed);

        stockService.postponeRecovery(waiting, now.plusSeconds(600));
        stockService.postponeRecovery(claimed, now.plusSeconds(600));

        assertThat(stockService.unclaimedSince(saleId, now.plusSeconds(60), 10)).isEmpty();
        assertThat(stockService.unclaimedSince(saleId, now.plusSeconds(900), 10)).containsExactly(waiting);
    }

    @Test
    void afterAReleaseTheSameUserAndKeyCanBuyAgain() {
        openSale(1, 1);
        UUID key = UUID.randomUUID();
        UUID first = stockService.reserve(saleId, user, key).reservationId();
        stockService.release(new Reservation(first, saleId, user, key));

        ReservationResult second = stockService.reserve(saleId, user, key);

        assertThat(second.outcome()).isEqualTo(Outcome.RESERVED);
        assertThat(second.reservationId()).isNotEqualTo(first);

        // A late duplicate of the first release must leave the second reservation alone.
        stockService.release(new Reservation(first, saleId, user, key));
        assertThat(stockService.reserve(saleId, user, key).reservationId()).isEqualTo(second.reservationId());
    }

    @Test
    void releasingForASaleThatIsNotLoadedCreatesNoStock() {
        assertThat(stockService.release(new Reservation(UUID.randomUUID(), saleId, user, UUID.randomUUID())))
                .isEqualTo(ReleaseResult.SALE_NOT_LOADED);

        assertThat(stockService.remaining(saleId)).isEmpty();
    }

    @Test
    void everyKeyExpires() {
        openSale(5, 1);
        UUID key = UUID.randomUUID();
        UUID released = stockService.reserve(saleId, user, key).reservationId();
        stockService.release(new Reservation(released, saleId, user, key));
        reserve(UUID.randomUUID());

        var keys = redis.keys("sale:{" + saleId + "}:*");

        assertThat(keys).hasSizeGreaterThanOrEqualTo(6)
                .allSatisfy(k -> assertThat(redis.getExpire(k)).as(k).isPositive());
    }

    private boolean openSale(int stock, int limit) {
        admit(saleId, user);
        return warmUp(stock, limit, now.minusSeconds(60), now.plusSeconds(600));
    }

    private boolean warmUp(int stock, int limit, Instant startsAt, Instant endsAt) {
        return stockService.warmUp(saleId, stock, limit, startsAt, endsAt, endsAt.plusSeconds(600));
    }

    private Reservation reserveFor(UUID userId) {
        UUID key = UUID.randomUUID();
        return new Reservation(stockService.reserve(saleId, userId, key).reservationId(), saleId, userId, key);
    }

    private ReservationResult reserve(UUID userId) {
        admit(saleId, userId);
        return stockService.reserve(saleId, userId, UUID.randomUUID());
    }
}
