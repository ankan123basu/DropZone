-- Loads a sale into Redis. Safe to run repeatedly and from several instances: only the first call has any effect.
-- KEYS: 1 config, 2 stock
-- ARGV: 1 total stock, 2 per-user limit, 3 starts at (ms), 4 ends at (ms), 5 keys expire at (ms)
-- Returns 1 if the sale was loaded, 0 if it was already there.

-- Without this check a second call would reset a half-sold sale to full stock and oversell it.
if redis.call('EXISTS', KEYS[1]) == 1 then
  return 0
end

redis.call('SET', KEYS[2], ARGV[1], 'PXAT', ARGV[5])
redis.call('HSET', KEYS[1], 'limit', ARGV[2], 'startsAt', ARGV[3], 'endsAt', ARGV[4], 'expiresAt', ARGV[5])
redis.call('PEXPIREAT', KEYS[1], ARGV[5])
return 1
