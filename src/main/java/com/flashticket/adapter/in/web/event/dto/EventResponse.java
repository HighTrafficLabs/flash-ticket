package com.flashticket.adapter.in.web.event.dto;

import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;

/** 이벤트 응답 DTO. */
public record EventResponse(
    Long id,
    String title,
    String description,
    ZonedDateTime startAt,
    ZonedDateTime endAt,
    EventStatus status) {

  public static EventResponse from(Event event) {
    return new EventResponse(
        event.getId(),
        event.getTitle(),
        event.getDescription(),
        event.getStartAt(),
        event.getEndAt(),
        event.getStatus());
  }
}
