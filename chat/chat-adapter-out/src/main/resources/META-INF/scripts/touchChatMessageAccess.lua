local messageAccessKey = KEYS[1]
local deletedMarkerKey = KEYS[2]

local messageId = ARGV[1]
local accessedAtMs = tonumber(ARGV[2])

-- 삭제 직전에 읽어 간 조회가 늦게 접근 기록을 다시 만들지 않게 한다. 남은 접근 기록은 삭제 재시도를
-- "범위 밖에 남은 본문" 으로 오판하게 만든다.
if redis.call("EXISTS", deletedMarkerKey) == 1 then
    return 0
end

redis.call("ZADD", messageAccessKey, accessedAtMs, messageId)
return 1
