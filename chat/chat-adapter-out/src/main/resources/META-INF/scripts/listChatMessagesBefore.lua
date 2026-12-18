local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local messageAccessKey = KEYS[3]
local lastMsgId = ARGV[1]
local lastCreatedAtMs = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])
local accessedAtMs = ARGV[4]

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

local bodies = redis.call("HMGET", bodyKey, unpack(ids))

-- 7일 정리용 접근 시각. 읽기와 같은 원자 단위라 그 사이 삭제된 메시지의 기록을 다시 만들지 않는다.
for i = 1, #ids do
    if bodies[i] then
        redis.call("ZADD", messageAccessKey, accessedAtMs, ids[i])
    end
end

return bodies
