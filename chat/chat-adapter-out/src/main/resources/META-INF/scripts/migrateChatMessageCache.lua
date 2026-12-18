local legacyKey = KEYS[1]
local orderKey = KEYS[2]
local bodyKey = KEYS[3]

-- 이전 구조(본문 JSON 을 정렬 집합 멤버로)를 순서·본문으로 옮기고 이전 키를 지운다.
-- 아직 MongoDB 에 저장되지 않은 메시지도 캐시에 남게 한다. 여러 번·여러 인스턴스가 돌아도 결과가 같다.
local entries = redis.call("ZRANGE", legacyKey, 0, -1, "WITHSCORES")
local moved = 0

for i = 1, #entries, 2 do
    local messageJson = entries[i]
    local createdAtMs = entries[i + 1]
    local ok, decoded = pcall(cjson.decode, messageJson)

    if ok and decoded and decoded["id"] then
        redis.call("ZADD", orderKey, "NX", createdAtMs, decoded["id"])
        redis.call("HSETNX", bodyKey, decoded["id"], messageJson)
        moved = moved + 1
    end
end

redis.call("UNLINK", legacyKey)
return moved
