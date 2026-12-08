-- 결제를 끝내지 않고 떠난 사용자의 입장 토큰 만료 (원자적 실행)
-- KEYS[1] = ENTRY_TOKEN_ISSUED  (ZSet, score = 발급 epoch ms)
-- KEYS[2] = ENTRY_TOKEN         (Hash, userId → eventId)
-- KEYS[3] = ENTRY_QUEUE_COUNT   (Hash, eventId → 남은 입장 슬롯)
-- ARGV[1] = 만료 기준 시각 (epoch ms)
-- return  = 반환한 슬롯 수

local expired = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', '(' .. ARGV[1])
local restored = 0
for _, u in ipairs(expired) do
    local eventId = redis.call('HGET', KEYS[2], u)
    -- 토큰이 없으면 이미 결제 완료로 main-server가 삭제한 것 → 슬롯을 돌려주지 않는다
    if eventId then
        redis.call('HDEL', KEYS[2], u)
        redis.call('HINCRBY', KEYS[3], eventId, 1)
        restored = restored + 1
    end
    redis.call('ZREM', KEYS[1], u)
end
return restored
