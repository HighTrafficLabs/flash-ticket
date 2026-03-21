package com.flashticket.application.port.in.queue;

import com.flashticket.domain.queue.QueueEntry;

/** 대기열 진입 인바운드 포트. */
public interface EnterQueueUseCase {

  QueueEntry enter(EnterQueueCommand command);

  record EnterQueueCommand(Long eventId, Long userId) {}
}
