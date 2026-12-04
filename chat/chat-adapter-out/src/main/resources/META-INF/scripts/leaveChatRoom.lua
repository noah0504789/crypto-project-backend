local roomInfoKey = KEYS[1]
local lastReadStateKey = KEYS[2]
local recentRoomKey = KEYS[3]

local roomId = ARGV[1]
local memberId = ARGV[2]

local current = redis.call("HGET", roomInfoKey, "member_ids")
if not current then
    return -2
end

local ok, members = pcall(cjson.decode, current)
if not ok or type(members) ~= "table" then
    return -2
end

local remaining = {}
for i = 1, #members do
    if members[i] ~= memberId then
        remaining[#remaining + 1] = members[i]
    end
end

if #remaining == #members then
    return -1
end

local encoded = #remaining == 0 and "[]" or cjson.encode(remaining)
redis.call("HDEL", lastReadStateKey, memberId)
redis.call("ZREM", recentRoomKey, roomId)
redis.call("HSET", roomInfoKey, "member_ids", encoded)

return #remaining
