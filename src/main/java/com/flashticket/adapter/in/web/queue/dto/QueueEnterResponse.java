package com.flashticket.adapter.in.web.queue.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.flashticket.domain.queue.QueueEntry;

/** 대기열 진입 응답 DTO. ID는 JavaScript의 안전한 정수 범위(2^53)를 넘으므로 문자열로 내보낸다. */
public record QueueEnterResponse(
    @JsonFormat(shape = JsonFormat.Shape.STRING) long eventId,
    @JsonFormat(shape = JsonFormat.Shape.STRING) long userId,
    String status,
    Long rank,
    long enteredAt) {

  public static QueueEnterResponse from(QueueEntry entry) {
    return new QueueEnterResponse(
        entry.getEventId(),
        entry.getUserId(),
        entry.getStatus().name(),
        entry.getRank(),
        entry.getEnteredAt());
  }
}
