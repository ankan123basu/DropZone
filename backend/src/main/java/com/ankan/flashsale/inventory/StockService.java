package com.ankan.flashsale.inventory;

import com.ankan.flashsale.inventory.ReservationResult.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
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
    private static final RedisScript<Long> RELEASE = script("release_stock.lua", Long.class);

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
                        keys.inFlight()),
                UUID.randomUUID().toString(),
                Reservation.inFlightSuffix(userId, idempotencyKey),
                String.valueOf(idempotencyTtl.toMillis()));

        Outcome outcome = Outcome.valueOf((String) reply.get(0));
        String reservationId = (String) reply.get(1);
        return new ReservationResult(outcome, reservationId.isEmpty() ? null : UUID.fromString(reservationId));
    }

    /** Puts a reserved unit back on sale. Calling it again for the same reservation does nothing. */
    public boolean release(Reservation reservation) {
        SaleKeys keys = new SaleKeys(reservation.saleId());
        Long released = redis.execute(
                RELEASE,
                List.of(
                        keys.config(),
                        keys.stock(),
                        keys.userCount(reservation.userId()),
                        keys.released(),
                        keys.inFlight(),
                        keys.idempotency(reservation.userId(), reservation.idempotencyKey())),
                reservation.id().toString(),
                reservation.inFlightEntry());
        if (released == -1) {
            log.warn("Reservation {} not released: sale {} is not in Redis", reservation.id(), reservation.saleId());
        }
        return released == 1;
    }

    /** Units left, or empty if the sale is not in Redis. */
    public OptionalInt remaining(UUID saleId) {
        String stock = redis.opsForValue().get(new SaleKeys(saleId).stock());
        return stock == null ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(stock));
    }

    /** Reservations that do not have an order yet. */
    public long inFlight(UUID saleId) {
        Long count = redis.opsForZSet().zCard(new SaleKeys(saleId).inFlight());
        return count == null ? 0 : count;
    }

    private static String millis(Instant instant) {
        return String.valueOf(instant.toEpochMilli());
    }

    private static <T> RedisScript<T> script(String file, Class<T> resultType) {
        return RedisScript.of(new ClassPathResource("redis/" + file), resultType);
    }
}
