package com.flashticket.domain.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
}
