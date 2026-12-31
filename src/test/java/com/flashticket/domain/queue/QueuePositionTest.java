package com.flashticket.domain.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QueuePositionTest {

  @Test
  @DisplayName("유효한 값으로 QueuePosition을 생성한다")
  void create_withValidValues() {
    QueuePosition position = new QueuePosition(5L, 100L, 30L);

    assertThat(position.rank()).isEqualTo(5L);
    assertThat(position.totalWaiting()).isEqualTo(100L);
    assertThat(position.estimatedWaitSeconds()).isEqualTo(30L);
  }

  @Test
  @DisplayName("rank가 음수이면 IllegalArgumentException을 던진다")
  void create_whenNegativeRank_throws() {
    assertThatThrownBy(() -> new QueuePosition(-1L, 100L, 30L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("rank");
  }

  @Test
  @DisplayName("totalWaiting이 음수이면 IllegalArgumentException을 던진다")
  void create_whenNegativeTotalWaiting_throws() {
    assertThatThrownBy(() -> new QueuePosition(0L, -1L, 30L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("totalWaiting");
  }

  @Test
  @DisplayName("estimatedWaitSeconds가 음수이면 IllegalArgumentException을 던진다")
  void create_whenNegativeEstimatedWaitSeconds_throws() {
    assertThatThrownBy(() -> new QueuePosition(0L, 100L, -1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("estimatedWaitSeconds");
  }

  @ParameterizedTest(name = "순번 {0}, 배치 {1}명, 주기 {2}ms → {3}초")
  @CsvSource({
    "0, 100, 3000, 3",
    "99, 100, 3000, 3",
    "100, 100, 3000, 6",
    "250, 100, 3000, 9",
    "0, 100, 1, 1", // 1초 미만은 올림
    "1, 1, 1500, 3",
    "2, 1, 1500, 5", // 4.5초는 올림
  })
  @DisplayName("estimate는 순번까지 필요한 통과 처리 횟수로 예상 대기 시간을 계산한다")
  void estimate_countsTicksUntilRank(
      long rank, int batchSize, long intervalMillis, long expectedSeconds) {
    assertThat(QueuePosition.estimate(rank, 1000L, batchSize, intervalMillis))
        .isEqualTo(new QueuePosition(rank, 1000L, expectedSeconds));
  }
}
