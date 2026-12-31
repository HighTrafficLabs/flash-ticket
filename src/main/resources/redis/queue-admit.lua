-- 정원 안에서 대기열 앞사람부터 통과시킨다.
--
-- KEYS[1] waiting    대기자 ZSET (score = 번호표)
-- KEYS[2] admitted   통과자 ZSET (score = 만료 시각, epoch millis)
-- ARGV[1] now        현재 시각 (epoch millis)
-- ARGV[2] expiresAt  이번에 통과하는 사용자의 만료 시각 (epoch millis)
-- ARGV[3] capacity   동시에 통과 상태일 수 있는 최대 인원
-- ARGV[4] batchSize  한 번에 통과시킬 최대 인원
--
-- 반환: 이번에 통과한 인원

redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', ARGV[1])

local free = tonumber(ARGV[3]) - redis.call('ZCARD', KEYS[2])
local count = math.min(free, tonumber(ARGV[4]))
if count <= 0 then
  return 0
end

-- ZPOPMIN 결과는 {member, score, member, score, ...} 순서다.
local popped = redis.call('ZPOPMIN', KEYS[1], count)
for i = 1, #popped, 2 do
  redis.call('ZADD', KEYS[2], ARGV[2], popped[i])
end
return #popped / 2
