-- 대기열 진입. 중복 확인, 번호표 발급, 추가를 한 번에 처리한다.
--
-- KEYS[1] waiting   대기자 ZSET (score = 번호표)
-- KEYS[2] admitted  통과자 ZSET (score = 만료 시각, epoch millis)
-- KEYS[3] seq       번호표 카운터
-- ARGV[1] userId
-- ARGV[2] now       현재 시각 (epoch millis)
--
-- 반환: 0 이상이면 새로 진입한 순번(0부터), -1 이미 대기 중, -2 이미 통과함

local expiresAt = redis.call('ZSCORE', KEYS[2], ARGV[1])
if expiresAt then
  if tonumber(expiresAt) > tonumber(ARGV[2]) then
    return -2
  end
  -- 만료된 통과 기록을 남겨 두면 한 사용자가 양쪽에 동시에 존재하게 된다.
  redis.call('ZREM', KEYS[2], ARGV[1])
end

if redis.call('ZSCORE', KEYS[1], ARGV[1]) then
  return -1
end

redis.call('ZADD', KEYS[1], redis.call('INCR', KEYS[3]), ARGV[1])
return redis.call('ZRANK', KEYS[1], ARGV[1])
