local orderKey = KEYS[1]
local bodyKey = KEYS[2]
local messageAccessKey = KEYS[3]
local roomInfoKey = KEYS[4]
local activityDirtyKey = KEYS[5]
local deletedMarkerKey = KEYS[6]

local messageId = ARGV[1]
local roomId = ARGV[2]
local activityMs = tonumber(ARGV[3])
local deletedMarkerTtlSeconds = tonumber(ARGV[4])

if messageId == nil or messageId == "" then
    return 0
end

if roomId == nil or roomId == "" then
    return 0
end

-- 저장 요청의 커밋 후 캐시 반영·조회 repair·접근 기록 갱신이 이 삭제보다 늦게 와도 메시지를 되살리지 못하게 표식을 남긴다.
local firstDelete = redis.call("SET", deletedMarkerKey, "1", "NX", "EX", deletedMarkerTtlSeconds) ~= false

-- 순서·본문·접근 기록에서 이 ID 만 지운다. 같은 방의 다른 메시지(저장 대기 중인 메시지 포함)는 그대로 둔다.
local removed = redis.call("ZREM", orderKey, messageId)
redis.call("HDEL", bodyKey, messageId)
redis.call("ZREM", messageAccessKey, messageId)

-- 캐시 순서 목록에 실제로 있었고 처음 남긴 삭제일 때만 한 번 줄인다(중복·재시도·캐시에 없던 메시지는 그대로).
if removed == 1 and firstDelete then
    local currentCnt = tonumber(redis.call("HGET", roomInfoKey, "msg_cnt") or "0")
    if currentCnt > 0 then
        redis.call("HINCRBY", roomInfoKey, "msg_cnt", -1)
    end
end

-- 멤버별 정렬 점수를 여기서 되돌리지 않는다. 방을 dirty 로 올려 두면 projector 가
-- 남은 최신 메시지를 기준으로 다시 계산한다. hard delete 는 watermark(last_msg_seq) 를 줄이지 않는다.
local dirtyScore = tonumber(redis.call("ZSCORE", activityDirtyKey, roomId))
if activityMs ~= nil and (dirtyScore == nil or activityMs > dirtyScore) then
    redis.call("ZADD", activityDirtyKey, activityMs, roomId)
end

if removed == 1 then
    return 1
end

return 2
