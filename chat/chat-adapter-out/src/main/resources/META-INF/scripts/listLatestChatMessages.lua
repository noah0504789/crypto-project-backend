local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local limit = tonumber(ARGV[1])

-- 순서와 본문을 한 번의 왕복으로 읽는다(두 번 나눠 읽으면 조회 p95 가 크게 늘었다).
-- 조회 중 삭제로 본문만 빠진 ID 는 nil 로 돌아가고 호출자가 건너뛴다.
local ids = redis.call("ZREVRANGE", orderKey, 0, limit - 1)
if #ids == 0 then
    return {}
end

return redis.call("HMGET", bodyKey, unpack(ids))
