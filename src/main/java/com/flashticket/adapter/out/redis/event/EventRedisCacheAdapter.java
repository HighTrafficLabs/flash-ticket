package com.flashticket.adapter.out.redis.event;

import com.flashticket.application.port.out.event.EventCachePort;
import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Event 캐시의 Redis 구현체.
 *
 * <p>Cache-Aside 패턴의 캐시 저장소로, TTL 1시간으로 자동 만료된다. Redis 장애 시에도 비즈니스 로직을 막지 않는다 (fail-open).
 */
@Component
public class EventRedisCacheAdapter implements EventCachePort {

  private static final Logger log = LoggerFactory.getLogger(EventRedisCacheAdapter.class);
  private static final String KEY_PREFIX = "event:";
  private static final Duration TTL = Duration.ofHours(1);

  private final StringRedisTemplate redisTemplate;

  public EventRedisCacheAdapter(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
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
      String key = KEY_PREFIX + event.getId();
      redisTemplate.opsForHash().putAll(key, toHash(event));
      redisTemplate.expire(key, TTL);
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
