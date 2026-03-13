package com.flashticket.global.exception;

/**
 * 애플리케이션 공통 예외 베이스.
 *
 * <p>application/adapter 계층에서 사용한다. 도메인 레이어는 표준 예외({@code IllegalArgumentException},
 * {@code NoSuchElementException} 등)를 던지고, 상위 계층에서 필요 시 이 예외로 변환한다.
 */
public class ApiException extends RuntimeException {

  private final ErrorCode errorCode;

  public ApiException(ErrorCode errorCode, String message) {
    super(message);
    this.errorCode = errorCode;
  }

  public ErrorCode getErrorCode() {
    return errorCode;
  }
}

