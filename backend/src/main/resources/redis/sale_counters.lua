-- Reads all live numbers of a sale at one moment, so that they add up even in the middle of a rush.
-- KEYS: 1 stock, 2 in-flight reservations, 3 released reservations, 4 queue, 5 admitted users
-- Returns {stock, in flight, released, waiting, admitted}. Stock is -1 if the sale is not loaded.

local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
return {
  tonumber(redis.call('GET', KEYS[1]) or '-1'),
  redis.call('ZCARD', KEYS[2]),
  redis.call('SCARD', KEYS[3]),
  redis.call('ZCARD', KEYS[4]),
  redis.call('ZCOUNT', KEYS[5], '(' .. now, '+inf')
}
