package com.flashticket.domain.queue;

/**
 * 대기열 순번 정보 값 객체.
 *
 * @param rank 현재 순번 (0-based)
 * @param totalWaiting 전체 대기 인원
 * @param estimatedWaitSeconds 예상 대기 시간 (초)
 */
public record QueuePosition(long rank, long totalWaiting, long estimatedWaitSeconds) {

  public QueuePosition {
    if (rank < 0) {
      throw new IllegalArgumentException("rank must be >= 0");
    }
    if (totalWaiting < 0) {
      throw new IllegalArgumentException("totalWaiting must be >= 0");
    }
    if (estimatedWaitSeconds < 0) {
      throw new IllegalArgumentException("estimatedWaitSeconds must be >= 0");
    }
  }
}
