local roomCount = tonumber(ARGV[1])
local argIndex = 2

for i = 1, roomCount do
    local base = (i - 1) * 2

    local roomInfoKey = KEYS[base + 1]
    local popularKey = KEYS[base + 2]

    local roomId = ARGV[argIndex]
    argIndex = argIndex + 1

    local popularity = tonumber(ARGV[argIndex])
    argIndex = argIndex + 1

    local infoPairCount = tonumber(ARGV[argIndex])
    argIndex = argIndex + 1

    for j = 1, infoPairCount do
        local field = ARGV[argIndex]
        local value = ARGV[argIndex + 1]

        redis.call("HSET", roomInfoKey, field, value)

        argIndex = argIndex + 2
    end

    local ttlSeconds = tonumber(ARGV[argIndex])
    argIndex = argIndex + 1

    if ttlSeconds ~= nil and ttlSeconds > 0 then
        redis.call("EXPIRE", roomInfoKey, ttlSeconds)
    end

    -- 인기방 목록은 통째로 있거나 없어야 한다(warmUpChatRoom 과 같다).
    if redis.call("EXISTS", popularKey) == 1 then
        redis.call("ZADD", popularKey, popularity, roomId)
    end
end

return true
