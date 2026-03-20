package com.flashticket.adapter.out.redis.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.support.IntegrationTest;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * {@link QueueRedisAdapter}의 Redis Sorted Set 기반 대기열 동작을 검증하는 통합 테스트.
 *
 * <p>Testcontainers(Redis)를 사용하며, 각 테스트 전에 Redis를 전부 초기화한다.
 */
@IntegrationTest
class QueueRedisAdapterTest {

  @Autowired private QueueRedisAdapter queueRedisAdapter;

  @Autowired private StringRedisTemplate redisTemplate;

  @BeforeEach
  void flushRedis() {
    redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
  }

  @Test
  @DisplayName("enter — 신규 사용자를 대기열에 추가하면 true를 반환한다")
  void enter_newUser_returnsTrue() {
    QueueEntry entry = QueueEntry.create(1L, 100L);

    boolean result = queueRedisAdapter.enter(entry);

    assertThat(result).isTrue();
  }

  @Test
  @DisplayName("enter — 이미 존재하는 사용자를 다시 추가하면 false를 반환한다")
  void enter_duplicateUser_returnsFalse() {
    QueueEntry entry = QueueEntry.create(1L, 100L);
    queueRedisAdapter.enter(entry);

    boolean result = queueRedisAdapter.enter(QueueEntry.create(1L, 100L));

    assertThat(result).isFalse();
  }

  @Test
  @DisplayName("getPosition — 대기열에 있는 사용자의 순번과 전체 대기 인원을 반환한다")
  void getPosition_existingUser_returnsCorrectPosition() {
    queueRedisAdapter.enter(QueueEntry.create(1L, 100L));
    queueRedisAdapter.enter(QueueEntry.create(1L, 101L));
    queueRedisAdapter.enter(QueueEntry.create(1L, 102L));

    Optional<QueuePosition> position = queueRedisAdapter.getPosition(1L, 101L);

    assertThat(position).isPresent();
    assertThat(position.get().totalWaiting()).isEqualTo(3L);
    assertThat(position.get().rank()).isGreaterThanOrEqualTo(0L);
    assertThat(position.get().estimatedWaitSeconds()).isGreaterThanOrEqualTo(0L);
  }

  @Test
  @DisplayName("getPosition — 대기열에 없는 사용자는 빈 Optional을 반환한다")
  void getPosition_nonExistentUser_returnsEmpty() {
    Optional<QueuePosition> position = queueRedisAdapter.getPosition(1L, 999L);

    assertThat(position).isEmpty();
  }

  @Test
  @DisplayName("leave — 대기열에서 사용자를 제거한다")
  void leave_removesUserFromQueue() {
    queueRedisAdapter.enter(QueueEntry.create(1L, 100L));

    queueRedisAdapter.leave(1L, 100L);

    assertThat(queueRedisAdapter.isInQueue(1L, 100L)).isFalse();
  }

  @Test
  @DisplayName("pollTopN — 진입 시각 순으로 상위 N명을 반환한다")
  void pollTopN_returnsTopEntriesOrderedByEnteredAt() throws InterruptedException {
    queueRedisAdapter.enter(QueueEntry.create(1L, 100L));
    Thread.sleep(2);
    queueRedisAdapter.enter(QueueEntry.create(1L, 101L));
    Thread.sleep(2);
    queueRedisAdapter.enter(QueueEntry.create(1L, 102L));

    List<QueueEntry> polled = queueRedisAdapter.pollTopN(1L, 2);

    assertThat(polled).hasSize(2);
    assertThat(polled.get(0).getUserId()).isEqualTo(100L);
    assertThat(polled.get(1).getUserId()).isEqualTo(101L);
  }

  @Test
  @DisplayName("pollTopN — 반환된 항목은 대기열에서 제거된다")
  void pollTopN_removesPolledEntriesFromQueue() throws InterruptedException {
    queueRedisAdapter.enter(QueueEntry.create(1L, 100L));
    Thread.sleep(2);
    queueRedisAdapter.enter(QueueEntry.create(1L, 101L));
    Thread.sleep(2);
    queueRedisAdapter.enter(QueueEntry.create(1L, 102L));

    queueRedisAdapter.pollTopN(1L, 2);

    assertThat(queueRedisAdapter.countWaiting(1L)).isEqualTo(1L);
    assertThat(queueRedisAdapter.isInQueue(1L, 100L)).isFalse();
    assertThat(queueRedisAdapter.isInQueue(1L, 101L)).isFalse();
    assertThat(queueRedisAdapter.isInQueue(1L, 102L)).isTrue();
  }

  @Test
  @DisplayName("countWaiting — 대기열 전체 대기 인원을 반환한다")
  void countWaiting_returnsCorrectCount() {
    queueRedisAdapter.enter(QueueEntry.create(1L, 100L));
    queueRedisAdapter.enter(QueueEntry.create(1L, 101L));

    long count = queueRedisAdapter.countWaiting(1L);

    assertThat(count).isEqualTo(2L);
  }

  @Test
  @DisplayName("isInQueue — 대기열에 있는 사용자는 true를 반환한다")
  void isInQueue_existingUser_returnsTrue() {
    queueRedisAdapter.enter(QueueEntry.create(1L, 100L));

    assertThat(queueRedisAdapter.isInQueue(1L, 100L)).isTrue();
  }

  @Test
  @DisplayName("isInQueue — 대기열에 없는 사용자는 false를 반환한다")
  void isInQueue_nonExistentUser_returnsFalse() {
    assertThat(queueRedisAdapter.isInQueue(1L, 999L)).isFalse();
  }
}
