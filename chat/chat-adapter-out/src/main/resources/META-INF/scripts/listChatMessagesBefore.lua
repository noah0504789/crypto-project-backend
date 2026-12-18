local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local lastMsgId = ARGV[1]
local lastCreatedAtMs = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])

-- 커서와 같은 밀리초의 메시지도 읽어 ID 로 경계를 가른다(MongoDB 정렬과 같은 createdAt desc, _id desc).
local entries = redis.call("ZREVRANGEBYSCORE", orderKey, lastCreatedAtMs, "-inf", "WITHSCORES", "LIMIT", 0, limit * 2)

local ids = {}
for i = 1, #entries, 2 do
    local id = entries[i]
    local score = tonumber(entries[i + 1])
    if score < lastCreatedAtMs or id < lastMsgId then
        ids[#ids + 1] = id
        if #ids == limit then
            break
        end
    end
end

if #ids == 0 then
    return {}
end

return redis.call("HMGET", bodyKey, unpack(ids))
