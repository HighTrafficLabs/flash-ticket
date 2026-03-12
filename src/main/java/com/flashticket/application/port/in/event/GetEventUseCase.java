package com.flashticket.application.port.in.event;

import com.flashticket.domain.event.Event;

/**
 * 단일 이벤트 조회 유즈케이스.
 *
 * <p>식별자로 이벤트를 조회한다.
 */
public interface GetEventUseCase {

  /**
   * ID로 이벤트를 조회한다.
   *
   * @param eventId 이벤트 ID
   * @return 이벤트
   * @throws java.util.NoSuchElementException 이벤트가 존재하지 않을 때
   */
  Event getEvent(Long eventId);
}

