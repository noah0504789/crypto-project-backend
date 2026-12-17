local roomInfoKey = KEYS[1]
local roomId = ARGV[1]

if roomId == nil or roomId == "" then
    return false
end

-- 방 정보는 지우고 다음 조회가 MongoDB 로 다시 채운다.
redis.call("UNLINK", roomInfoKey)

-- KEYS[2..]: 방을 뺄 인기방 목록(카테고리를 옮긴 경우 옛 카테고리).
for i = 2, #KEYS do
    redis.call("ZREM", KEYS[i], roomId)
end

return true