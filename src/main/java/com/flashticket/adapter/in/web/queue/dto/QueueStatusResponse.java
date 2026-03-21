package com.flashticket.adapter.in.web.queue.dto;

import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;

/** 대기열 상태(폴링·SSE) 응답 DTO. */
public record QueueStatusResponse(
    String status, Long rank, Long totalWaiting, Long estimatedWaitSeconds) {

  public static QueueStatusResponse from(QueueStatus queueStatus, QueuePosition position) {
    if (position == null) {
      return new QueueStatusResponse(queueStatus.name(), null, null, null);
    }
    return new QueueStatusResponse(
        queueStatus.name(),
        position.rank(),
        position.totalWaiting(),
        position.estimatedWaitSeconds());
  }
}
