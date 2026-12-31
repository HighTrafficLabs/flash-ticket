package com.flashticket.global.exception;

/**
 * 공통 에러 코드.
 *
 * <p>외부 응답은 {@code code} 필드로 식별하고, HTTP 상태는 {@link GlobalExceptionHandler}의 매핑을 따른다. {@code
 * message}는 디버깅·표시용이며 클라이언트 로직에 과도하게 의존하지 않는 것이 좋다.
 */
public enum ErrorCode {
  /** 요청 본문·파라미터·도메인 규칙 위반 등 클라이언트가 수정할 수 있는 입력 오류. */
  INVALID_REQUEST,
  /** 리소스가 없거나, 요청한 작업 대상이 존재하지 않는 경우. */
  NOT_FOUND,
  /** 경로는 있지만 요청한 HTTP 메서드를 지원하지 않는 경우. */
  METHOD_NOT_ALLOWED,
  /** 예상치 못한 서버 오류. 상세는 로그로만 남기고 응답 메시지는 일반화한다. */
  INTERNAL_ERROR,
  /** 재고 잔여량이 부족하여 차감·예매 등을 진행할 수 없는 경우. */
  INSUFFICIENT_STOCK,
  /** 동일 이벤트·좌석 등급 재고가 이미 있거나 DB 유니크 제약 위반에 해당하는 경우. */
  DUPLICATE_INVENTORY,
  /** 대기열에 이미 있거나 이미 통과(ELIGIBLE) 등 중복 진입이 허용되지 않는 경우. */
  ALREADY_IN_QUEUE,
  /** 대기열 조회·이탈 등에서 해당 사용자가 대기열에 없는 경우. */
  NOT_IN_QUEUE,
  /**
   * 대기열 저장소 장애로 진입·조회·이탈을 처리할 수 없는 경우. 잠시 후 다시 시도할 수 있다.
   *
   * <p>진입 요청이 이 코드를 받았다면 결과를 알 수 없다. 저장소가 진입을 처리한 뒤 응답만 유실됐을 수 있으므로, 클라이언트는 다시 진입하기 전에 {@code GET
   * /api/v1/queue/status}로 이미 들어갔는지 확인해야 한다.
   */
  QUEUE_UNAVAILABLE,
  /** 이벤트가 공개(PUBLISHED) 상태가 아니어서 대기열에 진입할 수 없는 경우. */
  EVENT_NOT_ON_SALE
}
