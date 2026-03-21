package com.flashticket.application.port.in.queue;

import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;

/** 대기열 상태 조회 인바운드 포트. */
public interface CheckQueuePositionUseCase {

  QueueStatusResult checkStatus(Long eventId, Long userId);

  /**
   * 대기열 상태 조회 결과.
   *
   * @param status 현재 상태 (WAITING / ELIGIBLE)
   * @param position 대기 중일 때의 순번 정보. ELIGIBLE 상태이면 null.
   */
  record QueueStatusResult(QueueStatus status, QueuePosition position) {}
}
