local messageKey = KEYS[1]
local messageAccessKey = KEYS[2]
local roomInfoKey = KEYS[3]
local activityDirtyKey = KEYS[4]
local deletedMarkerKey = KEYS[5]

local messageId = ARGV[1]
local roomId = ARGV[2]
local activityMs = tonumber(ARGV[3])
local deletedMarkerTtlSeconds = tonumber(ARGV[4])
local createdAtMs = tonumber(ARGV[5])

if messageId == nil or messageId == "" then
    return 0
end

if roomId == nil or roomId == "" then
    return 0
end

-- 저장 요청의 커밋 후 캐시 반영·조회 repair·접근 기록 갱신이 이 삭제보다 늦게 와도 메시지를 되살리지 못하게 표식을 남긴다.
-- 표식을 처음 남긴 삭제만 카운터를 줄이고 범위 밖 무효화를 한다 — 재시도·중복 삭제가 카운터를 또 줄이지 않는다.
local firstDelete = redis.call("SET", deletedMarkerKey, "1", "NX", "EX", deletedMarkerTtlSeconds) ~= false

local function findById(messageJsons)
    for _, messageJson in ipairs(messageJsons) do
        local ok, decoded = pcall(cjson.decode, messageJson)
        if ok and decoded and decoded["id"] == messageId then
            return messageJson
        end
    end
    return nil
end

local function decrementMsgCnt()
    local currentCnt = tonumber(redis.call("HGET", roomInfoKey, "msg_cnt") or "0")
    if currentCnt > 0 then
        redis.call("HINCRBY", roomInfoKey, "msg_cnt", -1)
    end
end

-- 생성 시각을 알면(저장된 메시지 취소) 점수가 곧 생성 시각이라 그 자리만 본다 — 방 크기와 무관하고, 없으면 캐시에 없는 것이다.
-- 모르면(본문이 MongoDB 에 없었다) 캐시에 있었다면 저장 요청이 넣은 것이라 최신 구간에서 찾는다.
local targetJson = nil
if createdAtMs ~= nil then
    targetJson = findById(redis.call("ZRANGEBYSCORE", messageKey, createdAtMs, createdAtMs))
else
    targetJson = findById(redis.call("ZREVRANGE", messageKey, 0, 199))
end

local result = 2
if targetJson ~= nil then
    redis.call("ZREM", messageKey, targetJson)
    redis.call("ZREM", messageAccessKey, messageId)
    if firstDelete then
        decrementMsgCnt()
    end
    result = 1
elseif firstDelete and createdAtMs == nil and redis.call("ZSCORE", messageAccessKey, messageId) then
    -- 저장 요청이 넣은 메시지(접근 기록 있음)인데 최신 구간 밖이다. 전체를 순회하지 않고
    -- 방 메시지 캐시를 지워 MongoDB 기준으로 다시 채우게 한다(조회 repair 는 삭제 표식을 읽지 않는다).
    redis.call("DEL", messageKey, messageAccessKey)
    decrementMsgCnt()
    result = 3
end

-- 멤버별 정렬 점수를 여기서 되돌리지 않는다. 방을 dirty 로 올려 두면 projector 가
-- 남은 최신 메시지를 기준으로 다시 계산한다. hard delete 는 watermark 를 줄이지 않는다.
local dirtyScore = tonumber(redis.call("ZSCORE", activityDirtyKey, roomId))
if activityMs ~= nil and (dirtyScore == nil or activityMs > dirtyScore) then
    redis.call("ZADD", activityDirtyKey, activityMs, roomId)
end

return result
