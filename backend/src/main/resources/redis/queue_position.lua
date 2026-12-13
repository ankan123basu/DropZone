-- Joins the waiting room, or looks up a user's place in it.
-- KEYS: 1 config, 2 stock, 3 queue, 4 admitted users
-- ARGV: 1 user, 2 'JOIN' or 'LOOK_UP'
-- Returns {state, number, sold out (1 or 0)}. The number is the place in the queue when WAITING, the end of the admission
-- (ms) when ADMITTED, and 0 otherwise.

local config = redis.call('HMGET', KEYS[1], 'endsAt', 'expiresAt')
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
-- The queue opens when the sale is loaded, shortly before it starts, so early buyers are already in line.
if not config[1] or now >= tonumber(config[1]) then
  return {'SALE_NOT_ACTIVE', 0, 0}
end

local soldOut = 0
if tonumber(redis.call('GET', KEYS[2]) or '0') <= 0 then
  soldOut = 1
end

local admittedUntil = redis.call('ZSCORE', KEYS[4], ARGV[1])
if admittedUntil and tonumber(admittedUntil) > now then
  return {'ADMITTED', tonumber(admittedUntil), soldOut}
end

if ARGV[2] == 'JOIN' then
  -- NX keeps the original place, so pressing Join again or reloading the page never sends anyone to the back.
  -- Built as text: Lua would round a number this long when it converts it.
  redis.call('ZADD', KEYS[3], 'NX', string.format('%s%06d', time[1], tonumber(time[2])), ARGV[1])
  redis.call('PEXPIREAT', KEYS[3], config[2])
end

local rank = redis.call('ZRANK', KEYS[3], ARGV[1])
if not rank then
  return {'NOT_QUEUED', 0, soldOut}
end
return {'WAITING', rank + 1, soldOut}
