-- Closes a sale early, so that nothing more is sold. Does nothing if the sale is not loaded or has already ended.
-- KEYS: 1 config

local endsAt = redis.call('HGET', KEYS[1], 'endsAt')
if not endsAt then
  return 0
end
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
if tonumber(endsAt) <= now then
  return 0
end
redis.call('HSET', KEYS[1], 'endsAt', now)
return 1
