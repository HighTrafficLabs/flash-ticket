package com.flashticket.adapter.in.web.event.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;

/** 이벤트 응답 DTO. ID는 JavaScript의 안전한 정수 범위(2^53)를 넘으므로 문자열로 내보낸다. */
public record EventResponse(
    @JsonFormat(shape = JsonFormat.Shape.STRING) Long id,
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
