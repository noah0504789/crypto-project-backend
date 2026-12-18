local messageKey = KEYS[1]
local messageCount = tonumber(ARGV[1])

-- KEYS[2..] 는 메시지마다의 삭제 표식 키다. 조회 repair 는 MongoDB 를 먼저 읽고 나서 캐시를 채우므로,
-- 그 사이 끝난 보상 삭제를 되돌리지 않게 표식이 있는 메시지는 넣지 않는다.
local argIndex = 2
for i = 1, messageCount do
    local createdAtMs = tonumber(ARGV[argIndex]); argIndex = argIndex + 1
    local messageJson = ARGV[argIndex]; argIndex = argIndex + 1

    if redis.call("EXISTS", KEYS[i + 1]) == 0 then
        redis.call("ZADD", messageKey, createdAtMs, messageJson)
    end
end

return true
