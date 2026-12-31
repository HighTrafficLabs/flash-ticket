package com.flashticket.application.port.in.queue;

/**
 * 대기열 통과 처리 인바운드 포트.
 *
 * <p>스케줄러가 주기적으로 호출하여 대기 중인 사용자를 ELIGIBLE 상태로 전이시킨다. 동시에 ELIGIBLE 상태인 인원은 설정된 정원을 넘지 않는다.
 */
public interface PromoteQueueUseCase {

  /**
   * 특정 이벤트 대기열에서 남은 정원만큼, 최대 배치 크기까지 ELIGIBLE 상태로 전이한다.
   *
   * @param eventId 이벤트 ID
   * @return 실제 전이된 인원 수
   */
  int promote(Long eventId);

  /** 활성 이벤트 전체에 대해 {@link #promote(Long)}를 실행한다. 한 이벤트의 실패가 다른 이벤트를 막지 않는다. */
  void promoteAll();
}
