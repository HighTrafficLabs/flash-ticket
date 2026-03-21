package com.flashticket.global.exception;

/**
 * 공통 에러 코드.
 *
 * <p>외부 응답은 에러 코드로 식별하고, 메시지는 디버깅/표시 용도로만 사용한다.
 */
public enum ErrorCode {
  INVALID_REQUEST,
  NOT_FOUND,
  INTERNAL_ERROR,
  INSUFFICIENT_STOCK,
  DUPLICATE_INVENTORY,
  ALREADY_IN_QUEUE,
  NOT_IN_QUEUE
}
