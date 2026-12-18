local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local messageAccessKey = KEYS[3]
local limit = tonumber(ARGV[1])
local accessedAtMs = ARGV[2]

-- 순서와 본문을 한 번의 왕복으로 읽는다(두 번 나눠 읽으면 조회 p95 가 크게 늘었다).
-- 조회 중 삭제로 본문만 빠진 ID 는 nil 로 돌아가고 호출자가 건너뛴다.
local ids = redis.call("ZREVRANGE", orderKey, 0, limit - 1)
if #ids == 0 then
    return {}
end

local bodies = redis.call("HMGET", bodyKey, unpack(ids))

-- 접근 기록 키를 넘긴 조회만 7일 정리용 접근 시각을 남긴다. 읽기와 같은 원자 단위라
-- 그 사이 삭제된 메시지의 기록을 다시 만들지 않고, 본문이 있는 메시지만 기록한다.
if messageAccessKey ~= nil then
    for i = 1, #ids do
        if bodies[i] then
            redis.call("ZADD", messageAccessKey, accessedAtMs, ids[i])
        end
    end
end

return bodies
