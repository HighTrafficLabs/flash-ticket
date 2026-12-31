package com.flashticket.support;

import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;

/** 이벤트 행이 필요한 테스트용 픽스처. */
public final class EventFixture {

  private EventFixture() {}

  /** 저장 전(ID 없음) 이벤트를 주어진 상태로 만든다. */
  public static Event event(EventStatus status) {
    ZonedDateTime startAt = ZonedDateTime.parse("2030-01-01T10:00:00Z");
    return Event.create("콘서트", "설명", startAt, startAt.plusHours(2), status);
  }
}
