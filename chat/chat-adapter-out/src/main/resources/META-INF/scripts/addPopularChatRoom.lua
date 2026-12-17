local popularKey = KEYS[1]

local roomId = ARGV[1]
local popularity = tonumber(ARGV[2])

if roomId == nil or roomId == "" or popularity == nil then
    return -1
end

-- 인기방 목록은 통째로 있거나 없어야 한다. 없는 목록에 방 하나만 넣으면 빠진 방이 있는 목록이 되므로 0 을 돌려
-- 호출자가 MongoDB 기준으로 목록을 통째로 만들게 한다.
if redis.call("EXISTS", popularKey) == 0 then
    return 0
end

redis.call("ZADD", popularKey, popularity, roomId)

return 1