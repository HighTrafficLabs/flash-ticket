package com.flashticket.domain.queue;

import java.util.Objects;

/**
 * 대기열 항목 도메인 모델.
 *
 * <p>이벤트 대기열에서 사용자의 위치와 상태를 불변으로 표현한다. 상태 전이는 새로운 인스턴스를 반환한다.
 */
public class QueueEntry {

  private final Long eventId;
  private final Long userId;
  private final QueueStatus status;
  private final long enteredAt;
  private final Long rank;

  private QueueEntry(Long eventId, Long userId, QueueStatus status, long enteredAt, Long rank) {
    this.eventId = eventId;
    this.userId = userId;
    this.status = status;
    this.enteredAt = enteredAt;
    this.rank = rank;
  }

  /**
   * WAITING 상태로 새 대기열 항목을 생성한다.
   *
   * @param eventId 이벤트 ID
   * @param userId 사용자 ID
   * @return 생성된 {@link QueueEntry}
   * @throws NullPointerException eventId 또는 userId가 null인 경우
   */
  public static QueueEntry create(Long eventId, Long userId) {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(userId, "userId must not be null");
    return new QueueEntry(eventId, userId, QueueStatus.WAITING, System.currentTimeMillis(), null);
  }

  /**
   * 저장된 대기열 항목을 복원한다.
   *
   * @param eventId 이벤트 ID
   * @param userId 사용자 ID
   * @param status 대기열 상태
   * @param enteredAt 진입 시각 (epoch millis)
   * @param rank 순번 (nullable)
   * @return 복원된 {@link QueueEntry}
   */
  public static QueueEntry reconstitute(
      Long eventId, Long userId, QueueStatus status, long enteredAt, Long rank) {
    return new QueueEntry(eventId, userId, status, enteredAt, rank);
  }

  /**
   * 순번이 설정된 새 인스턴스를 반환한다.
   *
   * @param rank 순번
   * @return 순번이 설정된 {@link QueueEntry}
   */
  public QueueEntry withRank(long rank) {
    return new QueueEntry(this.eventId, this.userId, this.status, this.enteredAt, rank);
  }

  /**
   * WAITING 상태에서 ELIGIBLE 상태로 전이한 새 인스턴스를 반환한다.
   *
   * @return ELIGIBLE 상태의 {@link QueueEntry}
   * @throws IllegalStateException 현재 상태가 WAITING이 아닌 경우
   */
  public QueueEntry toEligible() {
    if (this.status != QueueStatus.WAITING) {
      throw new IllegalStateException("Cannot transition to ELIGIBLE from status: " + this.status);
    }
    return new QueueEntry(
        this.eventId, this.userId, QueueStatus.ELIGIBLE, this.enteredAt, this.rank);
  }

  /**
   * WAITING 또는 ELIGIBLE 상태에서 EXPIRED 상태로 전이한 새 인스턴스를 반환한다.
   *
   * @return EXPIRED 상태의 {@link QueueEntry}
   * @throws IllegalStateException 현재 상태가 이미 EXPIRED인 경우
   */
  public QueueEntry toExpired() {
    if (this.status == QueueStatus.EXPIRED) {
      throw new IllegalStateException("Cannot transition to EXPIRED from status: " + this.status);
    }
    return new QueueEntry(
        this.eventId, this.userId, QueueStatus.EXPIRED, this.enteredAt, this.rank);
  }

  /** 구매 자격이 있는 상태인지 확인한다. */
  public boolean isEligible() {
    return this.status == QueueStatus.ELIGIBLE;
  }

  /** 만료된 상태인지 확인한다. */
  public boolean isExpired() {
    return this.status == QueueStatus.EXPIRED;
  }

  /** 이벤트 ID. */
  public Long getEventId() {
    return eventId;
  }

  /** 사용자 ID. */
  public Long getUserId() {
    return userId;
  }

  /** 대기열 상태. */
  public QueueStatus getStatus() {
    return status;
  }

  /** 진입 시각 (epoch millis). */
  public long getEnteredAt() {
    return enteredAt;
  }

  /** 순번. Redis에서 조회 후 설정되기 전까지 null일 수 있다. */
  public Long getRank() {
    return rank;
  }
}
