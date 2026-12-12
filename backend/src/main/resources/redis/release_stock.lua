-- Returns one reserved unit to the sale, at most once per reservation.
-- KEYS: 1 config, 2 stock, 3 user's count, 4 released reservations, 5 in-flight reservations,
--       6 idempotency key
-- ARGV: 1 reservation ID, 2 in-flight entry
-- Returns 1 if the unit was released, 0 if that had already happened, -1 if the sale is not in Redis.

local expiresAt = redis.call('HGET', KEYS[1], 'expiresAt')
if not expiresAt then
  return -1
end

-- SADD returns 0 for an existing member. A repeated call must not add the same unit back twice.
if redis.call('SADD', KEYS[4], ARGV[1]) == 0 then
  return 0
end
redis.call('PEXPIREAT', KEYS[4], expiresAt)

redis.call('INCR', KEYS[2])
redis.call('DECR', KEYS[3])
redis.call('ZREM', KEYS[5], ARGV[2])

-- Forget the idempotency key, or the client's retry would be handed this cancelled reservation.
-- The comparison protects a newer reservation that has since been made with the same key.
if redis.call('GET', KEYS[6]) == ARGV[1] then
  redis.call('DEL', KEYS[6])
end
return 1
