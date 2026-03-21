package com.flashticket.adapter.out.redis.queue;

import com.flashticket.application.port.out.queue.QueueRepositoryPort;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Component;

/**
 * 대기열 포트의 Redis Sorted Set 구현체.
 *
 * <p>Redis key: {@code queue:{eventId}} — Sorted Set, member = userId, score = enteredAt(epoch
 * millis). Redis 장애 시에도 비즈니스 로직을 막지 않는다 (fail-open).
 */
@Component
public class QueueRedisAdapter implements QueueRepositoryPort {

  private static final Logger log = LoggerFactory.getLogger(QueueRedisAdapter.class);
  private static final String KEY_PREFIX = "queue:";
  private static final String ACTIVE_EVENTS_KEY = "queue:events";
  private static final String ELIGIBLE_KEY_PREFIX = "queue:eligible:";

  /** 1인당 예상 처리 시간 (초). */
  private static final long SECONDS_PER_PERSON = 5L;

  private final StringRedisTemplate redisTemplate;

  public QueueRedisAdapter(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
  }

  /**
   * {@inheritDoc}
   *
   * <p>내부적으로 {@code ZADD NX}를 사용하여 중복 진입을 방지한다.
   */
  @Override
  public boolean enter(QueueEntry entry) {
    try {
      String key = buildKey(entry.getEventId());
      String member = String.valueOf(entry.getUserId());
      double score = entry.getEnteredAt();

      Boolean added = redisTemplate.opsForZSet().addIfAbsent(key, member, score);
      if (Boolean.TRUE.equals(added)) {
        redisTemplate.opsForSet().add(ACTIVE_EVENTS_KEY, String.valueOf(entry.getEventId()));
      }
      return Boolean.TRUE.equals(added);
    } catch (Exception e) {
      log.warn(
          "Redis queue enter failed for event {} user {}: {}",
          entry.getEventId(),
          entry.getUserId(),
          e.getMessage());
      return false;
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>ZRANK로 0-based 순번을 조회하고, ZCARD로 전체 대기 인원을 계산한다. 예상 대기 시간은 {@code rank *
   * SECONDS_PER_PERSON}으로 추정한다.
   */
  @Override
  public Optional<QueuePosition> getPosition(Long eventId, Long userId) {
    try {
      String key = buildKey(eventId);
      String member = String.valueOf(userId);

      Long rank = redisTemplate.opsForZSet().rank(key, member);
      if (rank == null) {
        return Optional.empty();
      }

      Long totalWaiting = redisTemplate.opsForZSet().zCard(key);
      long total = totalWaiting != null ? totalWaiting : 0L;
      long estimatedWaitSeconds = rank * SECONDS_PER_PERSON;

      return Optional.of(new QueuePosition(rank, total, estimatedWaitSeconds));
    } catch (Exception e) {
      log.warn(
          "Redis queue getPosition failed for event {} user {}: {}",
          eventId,
          userId,
          e.getMessage());
      return Optional.empty();
    }
  }

  /** {@inheritDoc} */
  @Override
  public void leave(Long eventId, Long userId) {
    try {
      redisTemplate.opsForZSet().remove(buildKey(eventId), String.valueOf(userId));
    } catch (Exception e) {
      log.warn(
          "Redis queue leave failed for event {} user {}: {}", eventId, userId, e.getMessage());
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>{@code ZPOPMIN}으로 score(enteredAt) 기준 오름차순 상위 N개를 원자적으로 꺼낸다.
   *
   * <p><b>주의:</b> 이 메서드는 단일 인스턴스 스케줄러에서 호출되어야 한다. 여러 인스턴스가 동시에 호출하면 {@code ZPOPMIN} 자체는 원자적이지만 중복
   * 통과 처리가 발생할 수 있다. 분산 환경에서는 ShedLock 등으로 스케줄러를 단일 인스턴스로 제한하거나 Lua 스크립트로 원자적 처리가 필요하다.
   */
  @Override
  public List<QueueEntry> pollTopN(Long eventId, int count) {
    try {
      String key = buildKey(eventId);
      Set<TypedTuple<String>> popped = redisTemplate.opsForZSet().popMin(key, count);
      if (popped == null || popped.isEmpty()) {
        return List.of();
      }

      List<QueueEntry> result = new ArrayList<>(popped.size());
      for (TypedTuple<String> tuple : popped) {
        Long userId = Long.valueOf(tuple.getValue());
        long enteredAt = tuple.getScore() != null ? tuple.getScore().longValue() : 0L;
        result.add(QueueEntry.reconstitute(eventId, userId, QueueStatus.ELIGIBLE, enteredAt, null));
      }
      return result;
    } catch (Exception e) {
      log.warn("Redis queue pollTopN failed for event {}: {}", eventId, e.getMessage());
      return List.of();
    }
  }

  /** {@inheritDoc} */
  @Override
  public long countWaiting(Long eventId) {
    try {
      Long count = redisTemplate.opsForZSet().zCard(buildKey(eventId));
      return count != null ? count : 0L;
    } catch (Exception e) {
      log.warn("Redis queue countWaiting failed for event {}: {}", eventId, e.getMessage());
      return 0L;
    }
  }

  /** {@inheritDoc} */
  @Override
  public boolean isInQueue(Long eventId, Long userId) {
    try {
      Double score = redisTemplate.opsForZSet().score(buildKey(eventId), String.valueOf(userId));
      return score != null;
    } catch (Exception e) {
      log.warn(
          "Redis queue isInQueue failed for event {} user {}: {}", eventId, userId, e.getMessage());
      return false;
    }
  }

  /** {@inheritDoc} */
  @Override
  public Set<Long> getActiveQueueEventIds() {
    try {
      Set<String> members = redisTemplate.opsForSet().members(ACTIVE_EVENTS_KEY);
      if (members == null || members.isEmpty()) {
        return Set.of();
      }
      Set<Long> result = new HashSet<>(members.size());
      for (String member : members) {
        result.add(Long.valueOf(member));
      }
      return result;
    } catch (Exception e) {
      log.warn("Redis getActiveQueueEventIds failed: {}", e.getMessage());
      return Set.of();
    }
  }

  /** {@inheritDoc} */
  @Override
  public void markEligible(Long eventId, Long userId, long ttlSeconds) {
    try {
      String key = buildEligibleKey(eventId, userId);
      redisTemplate.opsForValue().set(key, "1", Duration.ofSeconds(ttlSeconds));
    } catch (Exception e) {
      log.warn(
          "Redis markEligible failed for event {} user {}: {}", eventId, userId, e.getMessage());
    }
  }

  /** {@inheritDoc} */
  @Override
  public boolean isEligible(Long eventId, Long userId) {
    try {
      return Boolean.TRUE.equals(redisTemplate.hasKey(buildEligibleKey(eventId, userId)));
    } catch (Exception e) {
      log.warn(
          "Redis isEligible failed for event {} user {}: {}", eventId, userId, e.getMessage());
      return false;
    }
  }

  private String buildKey(Long eventId) {
    return KEY_PREFIX + eventId;
  }

  private String buildEligibleKey(Long eventId, Long userId) {
    return ELIGIBLE_KEY_PREFIX + eventId + ":" + userId;
  }
}
