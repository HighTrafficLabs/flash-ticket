package com.flashticket.adapter.in.web.queue.dto;

import com.flashticket.domain.queue.QueueEntry;

/** 대기열 진입 응답 DTO. */
public record QueueEnterResponse(
    long eventId, long userId, String status, Long rank, long enteredAt) {

  public static QueueEnterResponse from(QueueEntry entry) {
    return new QueueEnterResponse(
        entry.getEventId(),
        entry.getUserId(),
        entry.getStatus().name(),
        entry.getRank(),
        entry.getEnteredAt());
  }
}
