package com.flashticket.global.exception;

/**
 * 애플리케이션 공통 예외 베이스.
 *
 * <p>application/adapter 계층에서 사용한다. 도메인 레이어는 표준 예외({@code IllegalArgumentException}, {@code
 * NoSuchElementException} 등)를 던지고, 상위 계층에서 필요 시 이 예외로 변환한다.
 */
public class ApiException extends RuntimeException {

  private final ErrorCode errorCode;

  /**
   * @param errorCode API 응답 {@code code} 및 HTTP 상태 매핑에 사용
   * @param message 클라이언트에 노출 가능한 설명(민감 정보 금지)
   */
  public ApiException(ErrorCode errorCode, String message) {
    this(errorCode, message, null);
  }

  /**
   * @param errorCode API 응답 {@code code} 및 HTTP 상태 매핑에 사용
   * @param message 클라이언트에 노출 가능한 설명(민감 정보 금지)
   * @param cause 원인 예외. 응답에는 포함되지 않는다.
   */
  public ApiException(ErrorCode errorCode, String message, Throwable cause) {
    super(message, cause);
    this.errorCode = errorCode;
  }

  /** 이 예외가 대응하는 {@link ErrorCode}. */
  public ErrorCode getErrorCode() {
    return errorCode;
  }
}
