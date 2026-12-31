package com.flashticket.adapter.out.redis.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.flashticket.application.port.out.queue.QueueRepositoryPort.EnterResult;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.QueueLookup;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * {@link QueueRedisAdapter}와 Lua 스크립트의 동작을 실제 Redis에서 검증하는 통합 테스트.
 *
 * <p>현재 시각을 인자로 넘겨 만료를 재현하므로 실제로 기다리지 않는다. 각 테스트 전에 Redis를 전부 초기화한다.
 */
@IntegrationTest
class QueueRedisAdapterTest {

  private static final long EVENT_ID = 1L;
  private static final Instant NOW = Instant.parse("2030-01-01T10:00:00Z");
  private static final Duration TTL = Duration.ofSeconds(300);

  @Autowired private QueueRedisAdapter queueRedisAdapter;

  @Autowired private StringRedisTemplate redisTemplate;

  @BeforeEach
  void flushRedis() {
    redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
  }

  @Test
  @DisplayName("enter — 신규 사용자는 도착 순서대로 0부터 순번을 받는다")
  void enter_newUsers_returnsRankInArrivalOrder() {
    assertThat(enter(300L, NOW)).isEqualTo(new EnterResult.Entered(0));
    assertThat(enter(20L, NOW)).isEqualTo(new EnterResult.Entered(1));
    assertThat(enter(1L, NOW)).isEqualTo(new EnterResult.Entered(2));
  }

  @Test
  @DisplayName("enter — 서버 시계가 뒤처진 인스턴스로 들어와도 새치기하지 못한다")
  void enter_withEarlierClock_doesNotJumpAhead() {
    enter(100L, NOW);

    assertThat(enter(101L, NOW.minusSeconds(60))).isEqualTo(new EnterResult.Entered(1));
  }

  @Test
  @DisplayName("enter — 이미 대기 중인 사용자는 순번을 잃지 않고 AlreadyWaiting 을 받는다")
  void enter_whenWaiting_returnsAlreadyWaiting() {
    enter(100L, NOW);
    enter(101L, NOW);

    assertThat(enter(100L, NOW)).isEqualTo(new EnterResult.AlreadyWaiting());
    assertThat(find(100L, NOW)).isEqualTo(new QueueLookup.Waiting(0, 2));
  }

  @Test
  @DisplayName("enter — 통과한 사용자는 만료 전까지 AlreadyAdmitted 를 받고, 만료 후에는 맨 뒤로 다시 진입한다")
  void enter_whenAdmitted_isRejectedUntilExpiry() {
    enter(100L, NOW);
    admit(1, 1, NOW);
    enter(101L, NOW);

    assertThat(enter(100L, NOW.plus(TTL).minusMillis(1)))
        .isEqualTo(new EnterResult.AlreadyAdmitted());
    assertThat(enter(100L, NOW.plus(TTL))).isEqualTo(new EnterResult.Entered(1));
    assertThat(redisTemplate.opsForZSet().zCard("queue:{1}:admitted")).isZero();
  }

  @Test
  @DisplayName("enter — 활성 이벤트 등록에 실패하면 스케줄러가 모르는 대기자를 남기지 않는다")
  void enter_whenActiveEventNotRegistered_addsNobody() {
    redisTemplate.opsForValue().set("queue:events", "not-a-set");

    assertThatThrownBy(() -> enter(100L, NOW))
        .isInstanceOf(ApiException.class)
        .extracting(e -> ((ApiException) e).getErrorCode())
        .isEqualTo(ErrorCode.QUEUE_UNAVAILABLE);
    assertThat(redisTemplate.hasKey("queue:{1}:waiting")).isFalse();
  }

  @Test
  @DisplayName("find — 대기열에 없는 사용자는 Absent 다")
  void find_unknownUser_returnsAbsent() {
    assertThat(find(999L, NOW)).isEqualTo(new QueueLookup.Absent());
  }

  @Test
  @DisplayName("find — 만료 시각이 지난 통과자는 스케줄러가 정리하기 전이라도 통과 상태가 아니다")
  void find_afterExpiry_returnsAbsentBeforeCleanup() {
    enter(100L, NOW);
    admit(1, 1, NOW);

    assertThat(find(100L, NOW.plus(TTL).minusMillis(1))).isEqualTo(new QueueLookup.Admitted());
    assertThat(find(100L, NOW.plus(TTL))).isEqualTo(new QueueLookup.Absent());
    assertThat(redisTemplate.opsForZSet().zCard("queue:{1}:admitted")).as("아직 정리 전").isOne();
  }

  @Test
  @DisplayName("admit — 앞사람부터 배치 크기만큼 통과시키고 뒷사람의 순번을 당긴다")
  void admit_movesFrontUsersUpToBatchSize() {
    enterUsers(5);

    assertThat(admit(10, 2, NOW)).isEqualTo(2);

    assertThat(find(1L, NOW)).isEqualTo(new QueueLookup.Admitted());
    assertThat(find(2L, NOW)).isEqualTo(new QueueLookup.Admitted());
    assertThat(find(3L, NOW)).isEqualTo(new QueueLookup.Waiting(0, 3));
  }

  @Test
  @DisplayName("admit — 정원이 차면 한 명도 통과시키지 않는다")
  void admit_whenFull_movesNobody() {
    enterUsers(5);

    assertThat(admit(3, 10, NOW)).isEqualTo(3);
    assertThat(admit(3, 10, NOW)).isZero();
    assertThat(find(4L, NOW)).isEqualTo(new QueueLookup.Waiting(0, 2));
  }

  @Test
  @DisplayName("admit — 정원 설정을 현재 통과 인원보다 낮춰도 기존 통과자를 내쫓지 않는다")
  void admit_whenCapacityLowered_keepsAdmittedUsers() {
    enterUsers(5);
    admit(3, 10, NOW);

    assertThat(admit(1, 10, NOW)).isZero();
    assertThat(find(3L, NOW)).isEqualTo(new QueueLookup.Admitted());
  }

  @Test
  @DisplayName("admit — 통과자가 만료되면 그 자리에 다음 사람이 통과한다")
  void admit_afterExpiry_reusesSlot() {
    enterUsers(2);
    admit(1, 10, NOW);

    assertThat(admit(1, 10, NOW.plus(TTL).minusMillis(1))).isZero();
    assertThat(admit(1, 10, NOW.plus(TTL))).isEqualTo(1);
    assertThat(find(2L, NOW.plus(TTL))).isEqualTo(new QueueLookup.Admitted());
  }

  @Test
  @DisplayName("leave — 통과자가 나가면 그 자리에 다음 사람이 통과한다")
  void leave_whenAdmitted_freesSlot() {
    enterUsers(2);
    admit(1, 10, NOW);

    queueRedisAdapter.leave(EVENT_ID, 1L);

    assertThat(find(1L, NOW)).isEqualTo(new QueueLookup.Absent());
    assertThat(admit(1, 10, NOW)).isEqualTo(1);
    assertThat(find(2L, NOW)).isEqualTo(new QueueLookup.Admitted());
  }

  @Test
  @DisplayName("leave — 대기자가 나가면 뒷사람 순번이 당겨지고, 여러 번 호출해도 결과가 같다")
  void leave_whenWaiting_isIdempotent() {
    enterUsers(2);

    queueRedisAdapter.leave(EVENT_ID, 1L);
    queueRedisAdapter.leave(EVENT_ID, 1L);

    assertThat(find(1L, NOW)).isEqualTo(new QueueLookup.Absent());
    assertThat(find(2L, NOW)).isEqualTo(new QueueLookup.Waiting(0, 1));
  }

  @Test
  @DisplayName("getActiveQueueEventIds — 진입이 있었던 이벤트만 반환한다")
  void getActiveQueueEventIds_returnsEnteredEvents() {
    assertThat(queueRedisAdapter.getActiveQueueEventIds()).isEmpty();

    enter(100L, NOW);

    assertThat(queueRedisAdapter.getActiveQueueEventIds()).containsExactly(EVENT_ID);
  }

  private void enterUsers(int count) {
    for (long userId = 1; userId <= count; userId++) {
      enter(userId, NOW);
    }
  }

  private EnterResult enter(Long userId, Instant now) {
    return queueRedisAdapter.enter(
        QueueEntry.reconstitute(EVENT_ID, userId, QueueStatus.WAITING, now.toEpochMilli(), null));
  }

  private QueueLookup find(Long userId, Instant now) {
    return queueRedisAdapter.find(EVENT_ID, userId, now);
  }

  private int admit(int capacity, int batchSize, Instant now) {
    return queueRedisAdapter.admit(EVENT_ID, capacity, batchSize, now, TTL);
  }
}
