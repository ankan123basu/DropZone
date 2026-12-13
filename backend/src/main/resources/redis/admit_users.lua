-- Lets the next users in the queue buy for a limited time.
-- KEYS: 1 config, 2 stock, 3 queue, 4 admitted users, 5 marker of the last batch
-- ARGV: 1 batch size, 2 admission lasts (ms), 3 shortest time between batches (ms)
-- Returns the number of users admitted.

local config = redis.call('HMGET', KEYS[1], 'startsAt', 'endsAt', 'expiresAt')
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
if not config[1] or now < tonumber(config[1]) or now >= tonumber(config[2]) then
  return 0
end

-- Nothing to buy. The queue keeps its order, and moves again if an unpaid order gives its unit back.
if tonumber(redis.call('GET', KEYS[2]) or '0') <= 0 then
  return 0
end

-- Every worker runs this job. Without the marker, two workers would admit people twice as fast.
if not redis.call('SET', KEYS[5], '1', 'NX', 'PX', ARGV[3]) then
  return 0
end

redis.call('ZREMRANGEBYSCORE', KEYS[4], '-inf', now)
local next = redis.call('ZPOPMIN', KEYS[3], ARGV[1])
-- The reply alternates between user and score.
for i = 1, #next, 2 do
  redis.call('ZADD', KEYS[4], now + tonumber(ARGV[2]), next[i])
end
if #next > 0 then
  redis.call('PEXPIREAT', KEYS[4], config[3])
end
return #next / 2
