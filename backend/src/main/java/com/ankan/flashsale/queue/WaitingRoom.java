package com.ankan.flashsale.queue;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.inventory.SaleKeys;
import com.ankan.flashsale.queue.QueueStatus.State;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

/**
 * A first come, first served line in front of a sale. Admission is stored per user, and the reserve script checks it,
 * so it cannot be passed on to someone else as a separate token could.
 */
@Service
public class WaitingRoom {

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> POSITION =
            RedisScript.of(new ClassPathResource("redis/queue_position.lua"), List.class);
    private static final RedisScript<Long> ADMIT =
            RedisScript.of(new ClassPathResource("redis/admit_users.lua"), Long.class);

    private final StringRedisTemplate redis;
    private final WaitingRoomProperties properties;

    public WaitingRoom(StringRedisTemplate redis, WaitingRoomProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    /** Safe to repeat: a user who is already waiting keeps their place. */
    public QueueStatus join(UUID saleId, UUID userId) {
        return position(saleId, userId, "JOIN");
    }

    public QueueStatus status(UUID saleId, UUID userId) {
        return position(saleId, userId, "LOOK_UP");
    }

    /** Admits the next batch and returns its size. */
    public long admitNextBatch(UUID saleId) {
        SaleKeys keys = new SaleKeys(saleId);
        return redis.execute(
                ADMIT,
                List.of(keys.config(), keys.stock(), keys.queue(), keys.admitted(), keys.lastBatch()),
                String.valueOf(properties.batchSize()),
                String.valueOf(properties.admissionTtl().toMillis()),
                // Slightly shorter than the interval, so that a run a few milliseconds early is not skipped.
                String.valueOf(properties.interval().toMillis() * 9 / 10));
    }

    private QueueStatus position(UUID saleId, UUID userId, String mode) {
        SaleKeys keys = new SaleKeys(saleId);
        List<?> reply = redis.execute(
                POSITION,
                List.of(keys.config(), keys.stock(), keys.queue(), keys.admitted()),
                userId.toString(),
                mode);
        String state = (String) reply.get(0);
        long number = (Long) reply.get(1);
        boolean soldOut = (Long) reply.get(2) == 1;
        if (state.equals("SALE_NOT_ACTIVE")) {
            throw new ApiException(ErrorCode.SALE_NOT_ACTIVE, "The queue for this sale is not open.");
        }
        return switch (State.valueOf(state)) {
            case WAITING -> new QueueStatus(State.WAITING, number, null, soldOut);
            case ADMITTED -> new QueueStatus(State.ADMITTED, null, Instant.ofEpochMilli(number), soldOut);
            case NOT_QUEUED -> new QueueStatus(State.NOT_QUEUED, null, null, soldOut);
        };
    }
}
