package com.flashticket.adapter.out.redis.event;

import com.flashticket.application.port.out.event.EventCachePort;
import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Event 캐시의 Redis 구현체.
 *
 * <p>Cache-Aside 패턴의 캐시 저장소로, {@code app.event.cache-ttl-seconds}가 지나면 자동 만료된다. 대기열 진입의 판매 상태 확인도 이
 * 캐시를 거치므로, 상태 변경은 최대 이 시간만큼 늦게 반영된다. Redis 장애 시에도 비즈니스 로직을 막지 않는다 (fail-open).
 */
@Component
public class EventRedisCacheAdapter implements EventCachePort {

  private static final Logger log = LoggerFactory.getLogger(EventRedisCacheAdapter.class);
  private static final String KEY_PREFIX = "event:";

  /** 저장과 만료 설정을 나누면 그 사이의 실패로 영원히 남는 키가 생긴다. ARGV는 TTL(초), 필드, 값, 필드, 값, ... 순서다. */
  private static final RedisScript<Long> PUT_SCRIPT =
      new DefaultRedisScript<>(
          """
          redis.call('HSET', KEYS[1], unpack(ARGV, 2))
          return redis.call('EXPIRE', KEYS[1], ARGV[1])
          """,
          Long.class);

  private final StringRedisTemplate redisTemplate;
  private final long ttlSeconds;

  /**
   * @throws IllegalArgumentException TTL이 0 이하인 경우. 저장 즉시 만료되어 모든 조회가 DB로 가는 설정으로 기동되지 않게 한다.
   */
  public EventRedisCacheAdapter(
      StringRedisTemplate redisTemplate,
      @Value("${app.event.cache-ttl-seconds:60}") long ttlSeconds) {
    if (ttlSeconds <= 0) {
      throw new IllegalArgumentException(
          "app.event.cache-ttl-seconds must be positive: " + ttlSeconds);
    }
    this.redisTemplate = redisTemplate;
    this.ttlSeconds = ttlSeconds;
  }

  @Override
  public Optional<Event> findById(Long id) {
    try {
      Map<Object, Object> entries = redisTemplate.opsForHash().entries(KEY_PREFIX + id);
      if (entries.isEmpty()) {
        return Optional.empty();
      }
      return Optional.of(fromHash(id, entries));
    } catch (Exception e) {
      log.warn("Redis cache read failed for event {}: {}", id, e.getMessage());
      return Optional.empty();
    }
  }

  @Override
  public void put(Event event) {
    try {
      List<String> args = new ArrayList<>();
      args.add(Long.toString(ttlSeconds));
      toHash(event)
          .forEach(
              (field, value) -> {
                args.add(field);
                args.add(value);
              });
      redisTemplate.execute(PUT_SCRIPT, List.of(KEY_PREFIX + event.getId()), args.toArray());
    } catch (Exception e) {
      log.warn("Redis cache write failed for event {}: {}", event.getId(), e.getMessage());
    }
  }

  @Override
  public void evict(Long id) {
    try {
      redisTemplate.delete(KEY_PREFIX + id);
    } catch (Exception e) {
      log.warn("Redis cache evict failed for event {}: {}", id, e.getMessage());
    }
  }

  private Map<String, String> toHash(Event event) {
    Map<String, String> hash = new HashMap<>();
    hash.put("title", event.getTitle());
    hash.put("startAt", event.getStartAt().toString());
    hash.put("endAt", event.getEndAt().toString());
    hash.put("status", event.getStatus().name());
    if (event.getDescription() != null) {
      hash.put("description", event.getDescription());
    }
    return hash;
  }

  private Event fromHash(Long id, Map<Object, Object> hash) {
    return Event.reconstitute(
        id,
        (String) hash.get("title"),
        (String) hash.getOrDefault("description", null),
        ZonedDateTime.parse((String) hash.get("startAt")),
        ZonedDateTime.parse((String) hash.get("endAt")),
        EventStatus.valueOf((String) hash.get("status")));
  }
}
