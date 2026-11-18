-- Lab 在派发前预约，Dify 在实际模型调用前核销。两端共用本脚本及 Redis 时钟。
local key = KEYS[1]
local run, window = ARGV[1], tonumber(ARGV[2])
local max_requests, max_tokens, estimate = tonumber(ARGV[3]), tonumber(ARGV[4]), tonumber(ARGV[5])
local clock = redis.call('TIME')
local now = clock[1] * 1000 + math.floor(clock[2] / 1000)
local remaining = window - (now % window)
local policy = table.concat(ARGV, ':', 2, 5)
local state = redis.call('HMGET', key, 'policy', 'requests', 'tokens', run)
if state[1] and state[1] ~= policy then return -1 end
local call = ARGV[6]
if call then
    -- Redis 已执行但回包丢失时，同一次申请只核销一次。节点重试是新的模型请求。
    if redis.call('HEXISTS', key, call) == 1 then return 0 end
    if state[4] == '1' then
        redis.call('HSET', key, run, 'used', call, 1)
        return 0
    end
elseif state[4] then
    return 0
end

local requests = tonumber(state[2]) or 0
local tokens = tonumber(state[3]) or 0
if requests + 1 > max_requests or tokens + estimate > max_tokens then return remaining end

redis.call('HSET', key, 'policy', policy, 'requests', requests + 1, 'tokens', tokens + estimate, call or run, 1)
redis.call('PEXPIREAT', key, now + remaining)
return 0
