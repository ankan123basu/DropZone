package com.ankan.flashsale.inventory;

import com.ankan.flashsale.inventory.ReservationResult.Outcome;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisZSetCommands.ZAddArgs;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

/** The only code that changes live stock. Every change goes through a Lua script so that it is atomic. */
@Service
public class StockService {

    private static final Logger log = LoggerFactory.getLogger(StockService.class);

    private static final RedisScript<Long> WARM_UP = script("warm_up_sale.lua", Long.class);
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RESERVE = script("reserve_stock.lua", List.class);
    private static final RedisScript<Long> CLAIM = script("claim_reservation.lua", Long.class);
    private static final RedisScript<Long> END = script("end_sale.lua", Long.class);
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> COUNTERS = script("sale_counters.lua", List.class);
    private static final RedisScript<String> RELEASE = script("release_stock.lua", String.class);

    private final StringRedisTemplate redis;
    private final Duration idempotencyTtl;

    public StockService(
            StringRedisTemplate redis, @Value("${dropzone.purchase.idempotency-ttl}") Duration idempotencyTtl) {
        this.redis = redis;
        this.idempotencyTtl = idempotencyTtl;
    }

    /** Loads a sale into Redis unless it is already there. Returns whether this call loaded it. */
    public boolean warmUp(
            UUID saleId, int totalStock, int perUserLimit, Instant startsAt, Instant endsAt, Instant expiresAt) {
        SaleKeys keys = new SaleKeys(saleId);
        Long loaded = redis.execute(
                WARM_UP,
                List.of(keys.config(), keys.stock()),
                String.valueOf(totalStock),
                String.valueOf(perUserLimit),
                millis(startsAt),
                millis(endsAt),
                millis(expiresAt));
        return loaded == 1;
    }

    public ReservationResult reserve(UUID saleId, UUID userId, UUID idempotencyKey) {
        SaleKeys keys = new SaleKeys(saleId);
        List<?> reply = redis.execute(
                RESERVE,
                List.of(
                        keys.config(),
                        keys.stock(),
                        keys.userCount(userId),
                        keys.idempotency(userId, idempotencyKey),
                        keys.inFlight(),
                        keys.admitted()),
                UUID.randomUUID().toString(),
                Reservation.inFlightSuffix(userId, idempotencyKey),
                String.valueOf(idempotencyTtl.toMillis()),
                userId.toString());

        Outcome outcome = Outcome.valueOf((String) reply.get(0));
        String reservationId = (String) reply.get(1);
        return new ReservationResult(outcome, reservationId.isEmpty() ? null : UUID.fromString(reservationId));
    }

    /**
     * Gives the reservation to order processing. Returns false if its unit has already gone back on sale, in which
     * case no order may be created.
     */
    public boolean claim(Reservation reservation) {
        SaleKeys keys = new SaleKeys(reservation.saleId());
        Long claimed = redis.execute(
                CLAIM,
                List.of(keys.released(), keys.inFlight()),
                reservation.id().toString(),
                reservation.inFlightEntry());
        return claimed == 1;
    }

    /** Puts a unit back on sale, unless order processing has already claimed the reservation. */
    public ReleaseResult releaseIfUnclaimed(Reservation reservation) {
        return release(reservation, "IN_FLIGHT_ONLY");
    }

    /**
     * Puts a unit back on sale even if the reservation was claimed. The caller must be certain that it has no active
     * order and never will.
     */
    public ReleaseResult release(Reservation reservation) {
        return release(reservation, "ALWAYS");
    }

    /**
     * Puts the unit of an expired order back on sale. The idempotency key is left alone, so a very late retry of the
     * original purchase still gets that reservation instead of silently buying again.
     */
    public ReleaseResult release(UUID saleId, UUID userId, UUID reservationId) {
        SaleKeys keys = new SaleKeys(saleId);
        // An order exists, so the reservation was claimed and has no in-flight entry to remove.
        return runRelease(
                saleId,
                reservationId,
                List.of(keys.config(), keys.stock(), keys.userCount(userId), keys.released(), keys.inFlight()),
                "",
                "ALWAYS");
    }

    private ReleaseResult release(Reservation reservation, String mode) {
        SaleKeys keys = new SaleKeys(reservation.saleId());
        return runRelease(
                reservation.saleId(),
                reservation.id(),
                List.of(
                        keys.config(),
                        keys.stock(),
                        keys.userCount(reservation.userId()),
                        keys.released(),
                        keys.inFlight(),
                        keys.idempotency(reservation.userId(), reservation.idempotencyKey())),
                reservation.inFlightEntry(),
                mode);
    }

    private ReleaseResult runRelease(
            UUID saleId, UUID reservationId, List<String> keys, String inFlightEntry, String mode) {
        ReleaseResult result = ReleaseResult.valueOf(
                redis.execute(RELEASE, keys, reservationId.toString(), inFlightEntry, mode));
        if (result == ReleaseResult.SALE_NOT_LOADED) {
            log.warn("Reservation {} not released: sale {} is not in Redis", reservationId, saleId);
        }
        return result;
    }

    /** Reservations made before {@code cutoff} that nobody has claimed yet, oldest first. */
    public List<Reservation> unclaimedSince(UUID saleId, Instant cutoff, int limit) {
        return redis.opsForZSet()
                .rangeByScore(new SaleKeys(saleId).inFlight(), 0, cutoff.toEpochMilli(), 0, limit)
                .stream()
                .map(entry -> Reservation.fromInFlightEntry(saleId, entry))
                .toList();
    }

    /** Units left, or empty if the sale is not in Redis. */
    public OptionalInt remaining(UUID saleId) {
        String stock = redis.opsForValue().get(new SaleKeys(saleId).stock());
        return stock == null ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(stock));
    }

    /** All live numbers of a sale, read at the same moment. */
    public SaleCounters counters(UUID saleId) {
        SaleKeys keys = new SaleKeys(saleId);
        List<?> reply = redis.execute(
                COUNTERS,
                List.of(keys.stock(), keys.inFlight(), keys.released(), keys.queue(), keys.admitted()));
        long stock = (Long) reply.get(0);
        return new SaleCounters(
                stock < 0 ? null : (int) stock,
                (Long) reply.get(1),
                (Long) reply.get(2),
                (Long) reply.get(3),
                (Long) reply.get(4));
    }

    /** Stops a sale before its planned end. Orders that already exist are not affected. */
    public void end(UUID saleId) {
        redis.execute(END, List.of(new SaleKeys(saleId).config()));
    }

    /** When the sale really ends, which is earlier than planned if it was stopped. Empty if it is not in Redis. */
    public Optional<Instant> endsAt(UUID saleId) {
        Object endsAt = redis.opsForHash().get(new SaleKeys(saleId).config(), "endsAt");
        return Optional.ofNullable(endsAt).map(value -> Instant.ofEpochMilli(Long.parseLong((String) value)));
    }

    /** Number of reservations that order processing has not claimed yet. */
    public long inFlight(UUID saleId) {
        Long count = redis.opsForZSet().zCard(new SaleKeys(saleId).inFlight());
        return count == null ? 0 : count;
    }

    /**
     * Restarts the waiting time of an unclaimed reservation, so that the recovery job does not publish it again on
     * every run while its event waits in a long Kafka backlog.
     */
    public void postponeRecovery(Reservation reservation, Instant now) {
        byte[] key = new SaleKeys(reservation.saleId()).inFlight().getBytes(StandardCharsets.UTF_8);
        byte[] entry = reservation.inFlightEntry().getBytes(StandardCharsets.UTF_8);
        // Only if it exists: the worker may have claimed it in the meantime, and adding it back would undo that.
        redis.execute((RedisCallback<Boolean>) connection ->
                connection.zSetCommands().zAdd(key, now.toEpochMilli(), entry, ZAddArgs.ifExists()));
    }

    private static String millis(Instant instant) {
        return String.valueOf(instant.toEpochMilli());
    }

    private static <T> RedisScript<T> script(String file, Class<T> resultType) {
        return RedisScript.of(new ClassPathResource("redis/" + file), resultType);
    }
}
