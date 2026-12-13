-- Reserves one unit for one user.
-- Redis runs a script start to finish with nothing in between, so no other buyer can act between
-- the checks and the decrement. That is the whole defence against overselling.
--
-- KEYS: 1 config, 2 stock, 3 user's count, 4 idempotency key, 5 in-flight reservations, 6 admitted users
-- ARGV: 1 new reservation ID, 2 rest of the in-flight entry (":user:idempotency key"), 3 idempotency TTL (ms), 4 user
-- Returns {outcome, reservation ID}. The ID is empty when the outcome is a rejection.

-- A retry gets its original answer. This comes first so that it still works once the sale has sold out or ended.
local previous = redis.call('GET', KEYS[4])
if previous then
  -- Still in flight means the worker has not claimed it. The first attempt may have reserved the unit and then timed out or
  -- crashed before publishing its event, so the caller has to publish it again.
  if redis.call('ZSCORE', KEYS[5], previous .. ARGV[2]) then
    return {'REPLAYED_IN_FLIGHT', previous}
  end
  return {'REPLAYED', previous}
end

-- A missing config means the sale is not loaded, or Redis lost its data. Both refuse to sell.
local config = redis.call('HMGET', KEYS[1], 'limit', 'startsAt', 'endsAt', 'expiresAt')
if not config[1] then
  return {'SALE_NOT_ACTIVE', ''}
end

-- Redis's own clock decides, so every app instance opens and closes the sale at the same instant.
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
if now < tonumber(config[2]) or now >= tonumber(config[3]) then
  return {'SALE_NOT_ACTIVE', ''}
end

if tonumber(redis.call('GET', KEYS[3]) or '0') >= tonumber(config[1]) then
  return {'LIMIT_REACHED', ''}
end

if tonumber(redis.call('GET', KEYS[2]) or '0') <= 0 then
  return {'SOLD_OUT', ''}
end

-- Last, so that nobody is sent to the waiting room for a sale they cannot buy from anyway.
local admittedUntil = redis.call('ZSCORE', KEYS[6], ARGV[4])
if not admittedUntil or tonumber(admittedUntil) <= now then
  return {'NOT_ADMITTED', ''}
end

-- Redis does not undo earlier writes if a script fails, so every check is above and only writes follow.
redis.call('DECR', KEYS[2])
redis.call('INCR', KEYS[3])
redis.call('PEXPIREAT', KEYS[3], config[4])
redis.call('SET', KEYS[4], ARGV[1], 'PX', ARGV[3])
redis.call('ZADD', KEYS[5], now, ARGV[1] .. ARGV[2])
redis.call('PEXPIREAT', KEYS[5], config[4])
return {'RESERVED', ARGV[1]}
