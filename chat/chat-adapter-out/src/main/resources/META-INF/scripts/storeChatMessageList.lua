local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local messageCount = tonumber(ARGV[1])

-- KEYS[3..] 는 메시지마다의 삭제 표식 키다. 조회 repair 는 MongoDB 를 먼저 읽고 나서 캐시를 채우므로,
-- 그 사이 끝난 보상 삭제를 되돌리지 않게 표식이 있는 메시지는 넣지 않는다.
local argIndex = 2
for i = 1, messageCount do
    local createdAtMs = tonumber(ARGV[argIndex]); argIndex = argIndex + 1
    local messageId = ARGV[argIndex]; argIndex = argIndex + 1
    local messageJson = ARGV[argIndex]; argIndex = argIndex + 1

    if redis.call("EXISTS", KEYS[i + 2]) == 0 then
        redis.call("ZADD", orderKey, createdAtMs, messageId)
        redis.call("HSET", bodyKey, messageId, messageJson)
    end
end

return true
