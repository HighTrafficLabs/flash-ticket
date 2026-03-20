package com.flashticket.domain.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class QueueEntryTest {

  @Test
  @DisplayName("create는 WAITING 상태와 enteredAt을 설정한다")
  void create_setsWaitingStatusAndEnteredAt() {
    long before = System.currentTimeMillis();
    QueueEntry entry = QueueEntry.create(1L, 42L);
    long after = System.currentTimeMillis();

    assertThat(entry.getEventId()).isEqualTo(1L);
    assertThat(entry.getUserId()).isEqualTo(42L);
    assertThat(entry.getStatus()).isEqualTo(QueueStatus.WAITING);
    assertThat(entry.getEnteredAt()).isBetween(before, after);
    assertThat(entry.getRank()).isNull();
  }

  @Test
  @DisplayName("withRank는 순번이 설정된 새 인스턴스를 반환한다")
  void withRank_returnsNewInstanceWithRank() {
    QueueEntry entry = QueueEntry.create(1L, 42L);

    QueueEntry withRank = entry.withRank(5L);

    assertThat(withRank.getRank()).isEqualTo(5L);
    assertThat(withRank.getEventId()).isEqualTo(1L);
    assertThat(withRank.getUserId()).isEqualTo(42L);
    assertThat(withRank.getStatus()).isEqualTo(QueueStatus.WAITING);
    assertThat(entry.getRank()).isNull();
  }

  @Test
  @DisplayName("toEligible은 WAITING을 ELIGIBLE로 전이한다")
  void toEligible_transitionsWaitingToEligible() {
    QueueEntry entry = QueueEntry.create(1L, 42L);

    QueueEntry eligible = entry.toEligible();

    assertThat(eligible.getStatus()).isEqualTo(QueueStatus.ELIGIBLE);
    assertThat(eligible.getEventId()).isEqualTo(1L);
    assertThat(eligible.getUserId()).isEqualTo(42L);
  }

  @Test
  @DisplayName("toEligible은 WAITING이 아닐 때 IllegalStateException을 던진다")
  void toEligible_whenNotWaiting_throwsIllegalStateException() {
    QueueEntry eligible = QueueEntry.create(1L, 42L).toEligible();
    QueueEntry expired = QueueEntry.create(1L, 42L).toExpired();

    assertThatThrownBy(eligible::toEligible).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(expired::toEligible).isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("toExpired는 WAITING을 EXPIRED로 전이한다")
  void toExpired_transitionsWaitingToExpired() {
    QueueEntry entry = QueueEntry.create(1L, 42L);

    QueueEntry expired = entry.toExpired();

    assertThat(expired.getStatus()).isEqualTo(QueueStatus.EXPIRED);
  }

  @Test
  @DisplayName("toExpired는 ELIGIBLE을 EXPIRED로 전이한다")
  void toExpired_transitionsEligibleToExpired() {
    QueueEntry entry = QueueEntry.create(1L, 42L).toEligible();

    QueueEntry expired = entry.toExpired();

    assertThat(expired.getStatus()).isEqualTo(QueueStatus.EXPIRED);
  }

  @Test
  @DisplayName("toExpired는 이미 EXPIRED이면 IllegalStateException을 던진다")
  void toExpired_whenAlreadyExpired_throwsIllegalStateException() {
    QueueEntry expired = QueueEntry.create(1L, 42L).toExpired();

    assertThatThrownBy(expired::toExpired).isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("eventId가 null이면 생성할 수 없다")
  void create_whenNullEventId_throws() {
    assertThatThrownBy(() -> QueueEntry.create(null, 42L)).isInstanceOf(NullPointerException.class);
  }

  @Test
  @DisplayName("userId가 null이면 생성할 수 없다")
  void create_whenNullUserId_throws() {
    assertThatThrownBy(() -> QueueEntry.create(1L, null)).isInstanceOf(NullPointerException.class);
  }

  @Test
  @DisplayName("reconstitute는 모든 필드를 복원한다")
  void reconstitute_restoresAllFields() {
    QueueEntry entry = QueueEntry.reconstitute(10L, 99L, QueueStatus.ELIGIBLE, 1700000000000L, 3L);

    assertThat(entry.getEventId()).isEqualTo(10L);
    assertThat(entry.getUserId()).isEqualTo(99L);
    assertThat(entry.getStatus()).isEqualTo(QueueStatus.ELIGIBLE);
    assertThat(entry.getEnteredAt()).isEqualTo(1700000000000L);
    assertThat(entry.getRank()).isEqualTo(3L);
  }

  @Test
  @DisplayName("isEligible은 ELIGIBLE 상태일 때 true를 반환한다")
  void isEligible_returnsTrueWhenEligible() {
    QueueEntry entry = QueueEntry.create(1L, 42L).toEligible();

    assertThat(entry.isEligible()).isTrue();
    assertThat(QueueEntry.create(1L, 42L).isEligible()).isFalse();
  }

  @Test
  @DisplayName("isExpired는 EXPIRED 상태일 때 true를 반환한다")
  void isExpired_returnsTrueWhenExpired() {
    QueueEntry entry = QueueEntry.create(1L, 42L).toExpired();

    assertThat(entry.isExpired()).isTrue();
    assertThat(QueueEntry.create(1L, 42L).isExpired()).isFalse();
  }
}
