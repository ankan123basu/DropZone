-- Called by the worker before it creates an order.
-- Releasing and claiming are both atomic, so for any reservation exactly one of them comes first and wins.
-- KEYS: 1 released reservations, 2 in-flight reservations
-- ARGV: 1 reservation ID, 2 in-flight entry
-- Returns 1 if an order may be created, 0 if the unit has already gone back on sale.

if redis.call('SISMEMBER', KEYS[1], ARGV[1]) == 1 then
  return 0
end

-- Claiming twice is allowed. If the worker crashes before saving the order, the redelivered event claims it again.
redis.call('ZREM', KEYS[2], ARGV[2])
return 1
