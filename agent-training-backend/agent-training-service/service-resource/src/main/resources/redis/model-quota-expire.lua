-- 待检查 ID 在脚本执行前取得，必须重新检查当前状态，不能覆盖并发完成的结算。
local time = redis.call('TIME')
local now = time[1] * 1000000 + time[2]
local expired = 0
for i, id in ipairs(ARGV) do
    local deadline = redis.call('ZSCORE', KEYS[1], id)
    if deadline and tonumber(deadline) <= now then
        local call = KEYS[i + 1]
        if redis.call('HGET', call, 'state') == 'PENDING' then
            redis.call('HSET', call, 'state', 'UNKNOWN')
            expired = expired + 1
        end
        redis.call('ZREM', KEYS[1], id)
    end
end
return expired
