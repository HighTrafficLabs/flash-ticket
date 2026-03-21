package com.flashticket.application.port.in.queue;

/**
 * 대기열 통과 처리 인바운드 포트.
 *
 * <p>스케줄러가 주기적으로 호출하여 대기 중인 사용자를 ELIGIBLE 상태로 전이시킨다.
 */
public interface PromoteQueueUseCase {

  /**
   * 특정 이벤트 대기열에서 최대 {@code count}명을 ELIGIBLE 상태로 전이한다.
   *
   * @param eventId 이벤트 ID
   * @param count 최대 통과 인원
   * @return 실제 전이된 인원 수
   */
  int promote(Long eventId, int count);

  /**
   * 활성 이벤트 전체에 대해 {@code count}명씩 ELIGIBLE 상태로 전이한다.
   *
   * @param count 이벤트당 최대 통과 인원
   */
  void promoteAll(int count);
}
