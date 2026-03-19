package com.flashticket.application.port.in.event;

import com.flashticket.domain.event.Event;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * 이벤트 목록 조회 유즈케이스.
 *
 * <p>페이징된 이벤트 목록을 조회한다.
 */
public interface ListEventsUseCase {

  /**
   * 페이징된 이벤트 목록을 조회한다.
   *
   * @param pageable 페이징 정보
   * @return 이벤트 페이지
   */
  Page<Event> listEvents(Pageable pageable);
}
