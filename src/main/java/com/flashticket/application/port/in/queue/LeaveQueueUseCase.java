package com.flashticket.application.port.in.queue;

/** 대기열 이탈 인바운드 포트. 대기열에 없는 사용자에 대해서도 성공으로 끝난다. */
public interface LeaveQueueUseCase {

  void leave(Long eventId, Long userId);
}
