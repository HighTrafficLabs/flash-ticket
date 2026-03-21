package com.flashticket.application.port.in.queue;

/** 대기열 이탈 인바운드 포트. */
public interface LeaveQueueUseCase {

  void leave(Long eventId, Long userId);
}
