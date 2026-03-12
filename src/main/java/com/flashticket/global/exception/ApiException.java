package com.flashticket.global.exception;

/**
 * 애플리케이션 공통 예외 베이스.
 *
 * <p>도메인/유즈케이스에서 의미 있는 실패를 표현할 때 사용하며, Web 어댑터에서 {@link ErrorCode}로 매핑된다.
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

