package com.flashticket.global.exception;

import java.time.Instant;

/**
 * 공통 에러 응답 DTO.
 *
 * @param code 에러 코드
 * @param message 사용자/클라이언트용 메시지
 * @param timestamp 발생 시각(UTC)
 */
public record ErrorResponse(String code, String message, Instant timestamp) {

  public static ErrorResponse of(ErrorCode code, String message) {
    return new ErrorResponse(code.name(), message, Instant.now());
  }
}

