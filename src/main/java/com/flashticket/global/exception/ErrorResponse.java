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

  /**
   * {@link ErrorCode}와 메시지로 표준 에러 본문을 만든다. {@code timestamp}는 호출 시각(UTC)으로 채운다.
   *
   * @param code 응답 JSON의 {@code code} 필드 값({@link ErrorCode#name()})
   * @param message {@code message} 필드
   * @return 동일 스키마의 에러 응답 레코드
   */
  public static ErrorResponse of(ErrorCode code, String message) {
    return new ErrorResponse(code.name(), message, Instant.now());
  }
}
