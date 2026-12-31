-- 대기열 이탈. 대기 중이든 통과한 뒤든 제거하며, 통과자였다면 자리가 하나 빈다.
--
-- KEYS[1] waiting   대기자 ZSET
-- KEYS[2] admitted  통과자 ZSET
-- ARGV[1] userId
--
-- 반환: 제거된 항목 수. 대기열에 없던 사용자면 0

return redis.call('ZREM', KEYS[1], ARGV[1]) + redis.call('ZREM', KEYS[2], ARGV[1])
