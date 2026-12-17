local messageKey = KEYS[1]
local messageAccessKey = KEYS[2]
local roomInfoKey = KEYS[3]
local readStateKey = KEYS[4]
local popularKey = KEYS[5]

local roomId = ARGV[1]

redis.call("UNLINK", messageKey, messageAccessKey, roomInfoKey, readStateKey)
redis.call("ZREM", popularKey, roomId)

for i = 6, #KEYS do
    redis.call("ZREM", KEYS[i], roomId)
end

return true
