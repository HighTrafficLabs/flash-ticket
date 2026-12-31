package com.flashticket.adapter.out.redis.queue;

import com.flashticket.application.port.out.queue.QueueRepositoryPort;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * 대기열 포트의 Redis 구현체.
 *
 * <p>이벤트마다 아래 키를 쓴다. 해시 태그 {@code {eventId}}가 같으므로 한 스크립트가 다루는 키는 항상 같은 클러스터 슬롯에 있다.
 *
 * <ul>
 *   <li>{@code queue:{eventId}:waiting} — 대기자 Sorted Set, score = 번호표
 *   <li>{@code queue:{eventId}:admitted} — 통과자 Sorted Set, score = 만료 시각(epoch millis)
 *   <li>{@code queue:{eventId}:seq} — 번호표 카운터
 * </ul>
 *
 * <p>상태를 바꾸는 연산은 Lua 스크립트로 원자적으로 처리하므로 여러 인스턴스가 동시에 호출해도 안전하다.
 *
 * <p>대기열은 fail-closed다. Redis 장애를 "대기열에 없음"이나 "중복 진입"으로 바꾸면 사용자가 잘못된 안내를 받으므로 {@link
 * ErrorCode#QUEUE_UNAVAILABLE}로 알린다.
 */
@Component
public class QueueRedisAdapter implements QueueRepositoryPort {

  private static final Logger log = LoggerFactory.getLogger(QueueRedisAdapter.class);
  private static final String ACTIVE_EVENTS_KEY = "queue:events";

  private static final RedisScript<Long> ENTER_SCRIPT = script("queue-enter.lua", Long.class);
  private static final RedisScript<Long> ADMIT_SCRIPT = script("queue-admit.lua", Long.class);
  private static final RedisScript<Long> LEAVE_SCRIPT = script("queue-leave.lua", Long.class);

  @SuppressWarnings("rawtypes")
  private static final RedisScript<List> STATUS_SCRIPT = script("queue-status.lua", List.class);

  /** {@code queue-enter.lua}가 순번 대신 돌려주는 코드. */
  private static final long ALREADY_WAITING = -1L;

  private static final long ALREADY_ADMITTED = -2L;

  private final StringRedisTemplate redisTemplate;

  public QueueRedisAdapter(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
  }

  /**
   * {@inheritDoc}
   *
   * <p>활성 이벤트 등록은 다른 슬롯의 키라 스크립트에 넣을 수 없다. 스크립트보다 먼저 실행해, 도중에 실패하더라도 스케줄러가 모르는 대기자가 생기지 않게 한다.
   */
  @Override
  public EnterResult enter(QueueEntry entry) {
    Long eventId = entry.getEventId();
    long result =
        translateFailure(
            "enter for event " + eventId,
            () -> {
              redisTemplate.opsForSet().add(ACTIVE_EVENTS_KEY, eventId.toString());
              return redisTemplate.execute(
                  ENTER_SCRIPT,
                  List.of(waitingKey(eventId), admittedKey(eventId), seqKey(eventId)),
                  entry.getUserId().toString(),
                  Long.toString(entry.getEnteredAt()));
            });
    if (result == ALREADY_WAITING) {
      return new EnterResult.AlreadyWaiting();
    }
    if (result == ALREADY_ADMITTED) {
      return new EnterResult.AlreadyAdmitted();
    }
    return new EnterResult.Entered(result);
  }

  /** {@inheritDoc} */
  @Override
  public QueueLookup find(Long eventId, Long userId, Instant now) {
    List<?> result =
        translateFailure(
            "find for event " + eventId,
            () ->
                redisTemplate.execute(
                    STATUS_SCRIPT,
                    List.of(waitingKey(eventId), admittedKey(eventId)),
                    userId.toString(),
                    Long.toString(now.toEpochMilli())));
    String state = (String) result.getFirst();
    return switch (state) {
      case "ADMITTED" -> new QueueLookup.Admitted();
      case "WAITING" -> new QueueLookup.Waiting((Long) result.get(1), (Long) result.get(2));
      case "ABSENT" -> new QueueLookup.Absent();
      default -> throw new IllegalStateException("Unknown queue state: " + state);
    };
  }

  /** {@inheritDoc} */
  @Override
  public void leave(Long eventId, Long userId) {
    translateFailure(
        "leave for event " + eventId,
        () ->
            redisTemplate.execute(
                LEAVE_SCRIPT,
                List.of(waitingKey(eventId), admittedKey(eventId)),
                userId.toString()));
  }

  /** {@inheritDoc} */
  @Override
  public int admit(Long eventId, int capacity, int batchSize, Instant now, Duration ttl) {
    return translateFailure(
            "admit for event " + eventId,
            () ->
                redisTemplate.execute(
                    ADMIT_SCRIPT,
                    List.of(waitingKey(eventId), admittedKey(eventId)),
                    Long.toString(now.toEpochMilli()),
                    Long.toString(now.plus(ttl).toEpochMilli()),
                    Integer.toString(capacity),
                    Integer.toString(batchSize)))
        .intValue();
  }

  /** {@inheritDoc} */
  @Override
  public Set<Long> getActiveQueueEventIds() {
    Set<String> members =
        translateFailure(
            "getActiveQueueEventIds", () -> redisTemplate.opsForSet().members(ACTIVE_EVENTS_KEY));
    return members.stream().map(Long::valueOf).collect(Collectors.toSet());
  }

  private static <T> T translateFailure(String operation, Supplier<T> command) {
    try {
      return command.get();
    } catch (DataAccessException e) {
      log.warn("Redis queue {} failed: {}", operation, e.getMessage());
      throw new ApiException(ErrorCode.QUEUE_UNAVAILABLE, "Queue is temporarily unavailable", e);
    }
  }

  /** 리소스를 그대로 넘기면 실행할 때마다 락을 잡고 파일 변경 여부를 확인하므로, 본문을 한 번만 읽어 넘긴다. */
  private static <T> RedisScript<T> script(String fileName, Class<T> resultType) {
    try {
      String body =
          new ClassPathResource("redis/" + fileName).getContentAsString(StandardCharsets.UTF_8);
      return new DefaultRedisScript<>(body, resultType);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String waitingKey(Long eventId) {
    return "queue:{" + eventId + "}:waiting";
  }

  private static String admittedKey(Long eventId) {
    return "queue:{" + eventId + "}:admitted";
  }

  private static String seqKey(Long eventId) {
    return "queue:{" + eventId + "}:seq";
  }
}
