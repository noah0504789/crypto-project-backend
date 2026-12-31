local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local messageAccessKey = KEYS[3]

local cutoffMs = tonumber(ARGV[1])
local batchSize = tonumber(ARGV[2])

local ids = redis.call("ZRANGE", orderKey, 0, batchSize - 1)

-- 남길 메시지를 만나면 멈춘다. 뒤의 만료 메시지까지 지우면 중간이 비어, 조회가 빠진 메시지를 알아채지 못한다.
-- 접근 기록이 없는 메시지는 기록을 남기지 않던 조회 repair 가 MongoDB 에서 채운 것이라 지워도 된다(저장 대기 메시지는 항상 기록이 있다).
local expired = {}
for i = 1, #ids do
    local accessedAtMs = tonumber(redis.call("ZSCORE", messageAccessKey, ids[i]) or "0")
    if accessedAtMs > cutoffMs then
        break
    end
    expired[#expired + 1] = ids[i]
end

if #expired > 0 then
    redis.call("ZREM", orderKey, unpack(expired))
    redis.call("HDEL", bodyKey, unpack(expired))
    redis.call("ZREM", messageAccessKey, unpack(expired))
end

return #expired
