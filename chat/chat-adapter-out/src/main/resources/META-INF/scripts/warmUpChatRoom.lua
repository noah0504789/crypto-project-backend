local roomInfoKey = KEYS[1]
local popularKey = KEYS[2]

local roomId = ARGV[1]
local popularity = tonumber(ARGV[2])
local infoPairCount = tonumber(ARGV[3])

-- room info 복원
local argIndex = 4

for i = 1, infoPairCount do
    local field = ARGV[argIndex]
    local value = ARGV[argIndex + 1]

    redis.call("HSET", roomInfoKey, field, value)

    argIndex = argIndex + 2
end

local ttlSeconds = tonumber(ARGV[argIndex])

if ttlSeconds ~= nil and ttlSeconds > 0 then
    redis.call("EXPIRE", roomInfoKey, ttlSeconds)
end

-- 인기방 목록은 통째로 있거나 없어야 한다. 지워진 목록에 방 하나만 넣으면 빠진 방이 있는 목록이 된다.
if redis.call("EXISTS", popularKey) == 1 then
    redis.call("ZADD", popularKey, popularity, roomId)
end

return true
