-- 대기열 상태 조회. 두 ZSET을 따로 읽으면 그 사이에 통과한 사용자가 양쪽 모두에 없는 것처럼 보이므로 한 번에 읽는다.
--
-- KEYS[1] waiting   대기자 ZSET (score = 번호표)
-- KEYS[2] admitted  통과자 ZSET (score = 만료 시각, epoch millis)
-- ARGV[1] userId
-- ARGV[2] now       현재 시각 (epoch millis)
--
-- 반환: {'ADMITTED'} | {'WAITING', 순번(0부터), 전체 대기 인원} | {'ABSENT'}

local expiresAt = redis.call('ZSCORE', KEYS[2], ARGV[1])
if expiresAt and tonumber(expiresAt) > tonumber(ARGV[2]) then
  return {'ADMITTED'}
end

local rank = redis.call('ZRANK', KEYS[1], ARGV[1])
if rank then
  return {'WAITING', rank, redis.call('ZCARD', KEYS[1])}
end
return {'ABSENT'}
