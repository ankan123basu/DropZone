-- Returns one reserved unit to the sale, at most once per reservation.
-- KEYS: 1 config, 2 stock, 3 user's count, 4 released reservations, 5 in-flight reservations,
--       6 idempotency key (optional)
-- ARGV: 1 reservation ID, 2 in-flight entry, 3 mode: IN_FLIGHT_ONLY or ALWAYS
-- Returns RELEASED, ALREADY_RELEASED, CLAIMED or SALE_NOT_LOADED.

local expiresAt = redis.call('HGET', KEYS[1], 'expiresAt')
if not expiresAt then
  return 'SALE_NOT_LOADED'
end

-- A repeated call must not add the same unit back twice.
if redis.call('SISMEMBER', KEYS[4], ARGV[1]) == 1 then
  return 'ALREADY_RELEASED'
end

-- The worker removes the in-flight entry when it claims a reservation (claim_reservation.lua). If it is gone, an order
-- exists or is being created, and returning the unit would sell it twice.
local wasInFlight = redis.call('ZREM', KEYS[5], ARGV[2]) == 1
if ARGV[3] == 'IN_FLIGHT_ONLY' and not wasInFlight then
  return 'CLAIMED'
end

redis.call('SADD', KEYS[4], ARGV[1])
redis.call('PEXPIREAT', KEYS[4], expiresAt)
redis.call('INCR', KEYS[2])
redis.call('DECR', KEYS[3])

-- Forget the idempotency key, or the client's retry would be handed this cancelled reservation.
-- The comparison protects a newer reservation that has since been made with the same key.
if KEYS[6] and redis.call('GET', KEYS[6]) == ARGV[1] then
  redis.call('DEL', KEYS[6])
end
return 'RELEASED'
