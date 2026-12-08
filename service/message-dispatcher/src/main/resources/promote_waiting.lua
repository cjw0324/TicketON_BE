-- 이벤트 하나의 대기열 정리 + 승격 (원자적 실행)
-- KEYS[1] = WAITING:{eventId}            (ZSet, member = userId)
-- KEYS[2] = WAITING_HEARTBEAT:{eventId}  (ZSet, score = 마지막 폴링 epoch ms)
-- KEYS[3] = ENTRY_QUEUE_COUNT            (Hash, eventId → 남은 입장 슬롯)
-- KEYS[4] = ENTRY_TOKEN                  (Hash, userId → eventId)
-- KEYS[5] = ENTRY_TOKEN_ISSUED           (ZSet, score = 토큰 발급 epoch ms)
-- ARGV[1] = eventId
-- ARGV[2] = 이번 틱 승격 상한 (메인 서버 부하 단계로 결정, 0이면 승격 중단)
-- ARGV[3] = now (epoch ms)
-- ARGV[4] = heartbeat 기준 시각 — 이보다 오래 폴링하지 않은 대기자는 제거
-- return  = 승격한 인원 수

-- 1) 폴링이 끊긴 대기자 제거 (SSE 연결 종료 감지를 대체)
local stale = redis.call('ZRANGEBYSCORE', KEYS[2], '-inf', '(' .. ARGV[4])
for _, u in ipairs(stale) do
    redis.call('ZREM', KEYS[1], u)
    redis.call('ZREM', KEYS[2], u)
end

-- 2) 승격 인원 = min(상한, 남은 슬롯). 0 이하이면 ZRANGE 0 -1(전체)이 되지 않도록 바로 종료
local remain = tonumber(redis.call('HGET', KEYS[3], ARGV[1]) or '0') or 0
local n = math.min(tonumber(ARGV[2]), remain)
if n <= 0 then
    return 0
end

-- 3) 상위 n명을 ZSet에서 꺼내 ENTRY_TOKEN Hash로 승격
local users = redis.call('ZRANGE', KEYS[1], 0, n - 1)
for _, u in ipairs(users) do
    redis.call('HSET', KEYS[4], u, ARGV[1])
    redis.call('ZADD', KEYS[5], ARGV[3], u)
    redis.call('ZREM', KEYS[1], u)
    redis.call('ZREM', KEYS[2], u)
end
if #users > 0 then
    redis.call('HINCRBY', KEYS[3], ARGV[1], -#users)
end
return #users
