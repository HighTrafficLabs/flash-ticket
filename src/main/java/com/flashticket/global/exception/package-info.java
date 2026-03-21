/**
 * HTTP API 공통 예외·에러 응답 처리.
 *
 * <p>{@link com.flashticket.global.exception.ApiException}은 비즈니스 규칙 위반을 {@link
 * com.flashticket.global.exception.ErrorCode}와 함께 표현하고, {@link
 * com.flashticket.global.exception.GlobalExceptionHandler}가 이를 {@link
 * com.flashticket.global.exception.ErrorResponse} JSON으로 변환한다.
 *
 * <p>도메인 계층은 순수 Java 예외를 유지하고, 애플리케이션/어댑터에서 {@code ApiException}으로 올리는 패턴을
 * 권장한다. 다만 {@link java.lang.IllegalArgumentException}, {@link java.lang.IllegalStateException}
 * 등은 핸들러에서 직접 매핑되어 동일한 응답 형식으로 나간다.
 */
package com.flashticket.global.exception;
