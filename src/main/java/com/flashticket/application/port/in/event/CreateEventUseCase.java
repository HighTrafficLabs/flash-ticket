package com.flashticket.application.port.in.event;

import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;

/**
 * 이벤트 생성 유즈케이스.
 *
 * <p>Web/메시지 어댑터 등에서 이 포트를 호출해 신규 이벤트를 생성한다.
 */
public interface CreateEventUseCase {

  /**
   * 신규 이벤트를 생성한다.
   *
   * @param command 이벤트 생성 명령
   * @return 생성된 이벤트
   */
  Event createEvent(CreateEventCommand command);

  /** 이벤트 생성에 필요한 데이터를 담는 명령 객체. */
  record CreateEventCommand(
      String title,
      String description,
      ZonedDateTime startAt,
      ZonedDateTime endAt,
      EventStatus status) {}
}

