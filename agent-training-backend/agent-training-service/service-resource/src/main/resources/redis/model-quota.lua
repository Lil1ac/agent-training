-- KEYS 由 ModelQuota.keys 显式传入，同一凭据共用一个 Redis 槽。
local call, calls, pending, active, background = unpack(KEYS, 1, 5)
local minute, tokens, week, credits, day, hour = unpack(KEYS, 6, 11)
local op, id, model, lane, amount, cost = unpack(ARGV, 1, 6)
local field = model .. ':' .. lane .. ':'
local clock = redis.call('TIME')
local now = clock[1] * 1000000 + clock[2]
local retention = 8 * 86400

-- Redis 脚本运行时出错不会回滚已执行的命令。先核对窗口索引、分项和总量，
-- 避免单个键丢失时把已用额度当成零。整库丢失仍需依赖持久化和恢复流程。
local function checkWindow(index, values)
    local count = redis.call('ZCARD', index)
    local fields = redis.call('HLEN', values)
    if count == 0 and fields == 0 then return end
    local total = redis.call('HGET', values, 'total')
    assert(fields == count + 1 and total and (count > 0 or total == '0'), 'incomplete quota window')
end

-- 窗口按调用时间逐笔移出，维护整数总量，避免每次准入遍历七天的明细。
-- 每批最多处理 256 笔。尚有积压时只清理，不预占，也不依据过期总量做决定。
local function trim(index, values, cutoff)
    local expired = redis.call('ZRANGEBYSCORE', index, '-inf', cutoff, 'LIMIT', 0, 257)
    if #expired == 0 then return true end
    local more = #expired > 256
    if more then expired[257] = nil end
    if values then
        local amounts = redis.call('HMGET', values, unpack(expired))
        -- 每笔最多两个 int 数量的 token，按最高微单价计算的 256 笔之和仍在精确整数范围内。
        local sum = 0
        for _, value in ipairs(amounts) do sum = sum + value end
        if sum > 0 then redis.call('HINCRBY', values, 'total', -sum) end
        redis.call('HDEL', values, unpack(expired))
    end
    redis.call('ZREM', index, unpack(expired))
    return not more
end

-- 空上限表示不限制，负上限表示单次预占已经超额。按非负十进制字符串比较，避免精度损失。
local function exceeds(used, ceiling)
    if ceiling == '' then return false end
    if string.sub(ceiling, 1, 1) == '-' then return true end
    used = used or '0'
    return #used > #ceiling or (#used == #ceiling and used > ceiling)
end

local function reserve(index, values, value, ttl)
    redis.call('ZADD', index, now, id)
    redis.call('HSET', values, id, value)
    redis.call('HINCRBY', values, 'total', value)
    redis.call('EXPIRE', index, ttl)
    redis.call('EXPIRE', values, ttl)
end

local function correct(values, value)
    -- 迟到结算不能重新创建已经滑出窗口的请求，也不能冲减后续请求。
    local original = redis.call('HGET', values, id)
    if original then
        redis.call('HINCRBY', values, 'total', value - original)
        redis.call('HSET', values, id, value)
    end
end

local function adjust(tokenDelta, costDelta)
    redis.call('INCRBY', day, tokenDelta)
    redis.call('HINCRBY', hour, field .. 'tokens', tokenDelta)
    redis.call('HINCRBY', hour, field .. 'micros', costDelta)
end

checkWindow(minute, tokens)
checkWindow(week, credits)
local daily = redis.call('GET', day)
local hourly = redis.call('HGET', hour, field .. 'tokens')
assert(not hourly or daily, 'missing daily quota')

if op == 'settle' then
    local state = redis.call('HGET', call, 'state')
    if not state then return -1 end
    if state ~= 'PENDING' then return 0 end
    -- 定时任务尚未运行时也不能凭迟到的结算退回超时请求的预算。
    if tonumber(redis.call('HGET', call, 'lease_until')) <= now then
        redis.call('HSET', call, 'state', 'UNKNOWN')
        redis.call('ZREM', pending, id)
        return 0
    end
    assert(hourly and redis.call('HGET', hour, field .. 'micros'), 'missing hourly quota')
    local outcome = ARGV[7]
    local tokenDelta = amount - redis.call('HGET', call, 'tokens')
    local costDelta = cost - redis.call('HGET', call, 'micros')
    correct(tokens, amount)
    correct(credits, cost)
    adjust(tokenDelta, costDelta)
    -- 明确拒绝仍计一次 RPM。结果未知时保留并发到租约截止，也不退还估计开销。
    if outcome ~= 'UNKNOWN' then
        redis.call('ZREM', active, id)
        redis.call('ZREM', background, id)
    end
    redis.call('ZREM', pending, id)
    redis.call('HSET', call, 'state', outcome, 'tokens', amount, 'micros', cost, 'settled_at', now)
    return 1
end

local lease, expectedHour, capacity, maxBackground, rpm = unpack(ARGV, 7, 11)
if math.floor(clock[1] / 3600) ~= tonumber(expectedHour) then return -now end
if redis.call('EXISTS', call) == 1 then return 0 end
redis.call('ZREMRANGEBYSCORE', active, '-inf', now)
redis.call('ZREMRANGEBYSCORE', background, '-inf', now)
if redis.call('ZCARD', active) >= tonumber(capacity)
    or (lane ~= 'INTERACTIVE' and redis.call('ZCARD', background) >= tonumber(maxBackground)) then
    return 0
end
local callsReady = trim(calls, nil, now - retention * 1000000)
local minuteReady = trim(minute, tokens, now - 60000000)
local weekReady = trim(week, credits, now - 604800000000)
if not callsReady or not minuteReady or not weekReady then
    return -1
end
if (rpm ~= '0' and redis.call('ZCARD', minute) >= tonumber(rpm))
    or exceeds(redis.call('HGET', tokens, 'total'), ARGV[12])
    or exceeds(daily, ARGV[13])
    or exceeds(redis.call('HGET', credits, 'total'), ARGV[14]) then
    return 0
end

local deadline = now + lease * 1000000
redis.call('ZADD', active, deadline, id)
redis.call('EXPIRE', active, 90)
if lane ~= 'INTERACTIVE' then
    redis.call('ZADD', background, deadline, id)
    redis.call('EXPIRE', background, 90)
end
redis.call('ZADD', pending, deadline, id)
redis.call('ZADD', calls, now, id)
redis.call('HSET', call, 'model', model, 'workload', lane, 'state', 'PENDING',
    'admitted_at', now, 'lease_until', deadline, 'reserved_tokens', amount, 'tokens', amount, 'micros', cost)
redis.call('EXPIRE', call, retention)
redis.call('EXPIRE', calls, retention)
redis.call('EXPIRE', pending, retention)
-- TTL 只负责整池闲置后的清理，毫秒级的到期取整不能比微秒滑窗更早释放额度。
reserve(minute, tokens, amount, 61)
reserve(week, credits, cost, 7 * 86400 + 1)
adjust(amount, cost)
redis.call('HINCRBY', hour, field .. 'requests', 1)
redis.call('EXPIRE', day, retention)
redis.call('EXPIRE', hour, 90 * 86400)
return now
