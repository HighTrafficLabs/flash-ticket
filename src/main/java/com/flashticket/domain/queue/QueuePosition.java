package com.flashticket.domain.queue;

/**
 * 대기열 순번 정보 값 객체.
 *
 * @param rank 현재 순번 (0-based)
 * @param totalWaiting 전체 대기 인원
 * @param estimatedWaitSeconds 예상 대기 시간 (초). {@link #estimate}의 가정을 따른다.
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

  /**
   * 스케줄러가 매번 배치를 가득 채워 통과시킬 때 이 순번까지 걸리는 시간으로 예상 대기 시간을 계산한다.
   *
   * <p>통과는 빈자리가 있어야 일어나므로 이 값은 하한이다. 정원이 차 있으면 앞사람이 나가거나 만료될 때까지 더 걸린다. 단, 스케줄러를 실행하는 인스턴스가 한 대라고
   * 가정한다. 여러 대가 함께 실행하면 이보다 빨리 통과할 수 있다.
   *
   * @param rank 현재 순번 (0-based)
   * @param totalWaiting 전체 대기 인원
   * @param batchSize 한 번에 통과시키는 최대 인원
   * @param intervalMillis 통과 처리 주기 (ms)
   */
  public static QueuePosition estimate(
      long rank, long totalWaiting, int batchSize, long intervalMillis) {
    long ticks = rank / batchSize + 1;
    return new QueuePosition(rank, totalWaiting, Math.ceilDiv(ticks * intervalMillis, 1000));
  }
}
