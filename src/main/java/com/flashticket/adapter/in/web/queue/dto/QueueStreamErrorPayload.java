package com.flashticket.adapter.in.web.queue.dto;

import com.flashticket.global.exception.ApiException;

/** SSE {@code queue-error} 이벤트 페이로드. */
public record QueueStreamErrorPayload(String code, String message) {

  public static QueueStreamErrorPayload from(ApiException e) {
    return new QueueStreamErrorPayload(e.getErrorCode().name(), e.getMessage());
  }
}
