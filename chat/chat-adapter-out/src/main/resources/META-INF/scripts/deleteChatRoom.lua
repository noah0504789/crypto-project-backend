local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local messageAccessKey = KEYS[3]
local roomInfoKey = KEYS[4]
local readStateKey = KEYS[5]
local popularKey = KEYS[6]

local roomId = ARGV[1]

redis.call("UNLINK", orderKey, bodyKey, messageAccessKey, roomInfoKey, readStateKey)
redis.call("ZREM", popularKey, roomId)

for i = 7, #KEYS do
    redis.call("ZREM", KEYS[i], roomId)
end

return true
