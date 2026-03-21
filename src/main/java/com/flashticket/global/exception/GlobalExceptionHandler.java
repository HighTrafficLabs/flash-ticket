package com.flashticket.global.exception;

import jakarta.validation.ConstraintViolationException;
import java.sql.SQLException;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * REST API 전역 예외 처리.
 *
 * <p>컨트롤러 밖으로 전파된 예외를 {@link ErrorResponse} 형태로 변환한다. 우선순위는 Spring MVC의 핸들러 매칭 규칙을 따르며, 구체적인 타입이
 * 먼저, {@link #handleUnhandled(Exception)}은 최후의 망이다.
 *
 * <h2>HTTP 상태와 {@link ErrorCode} 매핑 요약</h2>
 *
 * <ul>
 *   <li>{@link ApiException} — {@code errorCode}별로 400 / 404 / 409 / 500 구분
 *   <li>검증 실패·잘못된 인자 — 400 {@link ErrorCode#INVALID_REQUEST}
 *   <li>도메인 불변식 위반 등 {@link IllegalStateException} — 400 {@link ErrorCode#INVALID_REQUEST}
 *   <li>{@link DataIntegrityViolationException} — 원인이 유니크/중복 키로 판별되면 409 {@link
 *       ErrorCode#DUPLICATE_INVENTORY}, 그 외 제약 위반은 400 {@link ErrorCode#INVALID_REQUEST}
 *   <li>미처리 예외 — 500 {@link ErrorCode#INTERNAL_ERROR}
 * </ul>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  /**
   * 유즈케이스·서비스에서 의도적으로 던진 비즈니스 예외.
   *
   * @see ErrorCode
   */
  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ErrorResponse> handleApiException(ApiException e) {
    HttpStatus status =
        switch (e.getErrorCode()) {
          case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case INTERNAL_ERROR -> HttpStatus.INTERNAL_SERVER_ERROR;
          case INSUFFICIENT_STOCK -> HttpStatus.CONFLICT;
          case DUPLICATE_INVENTORY -> HttpStatus.CONFLICT;
          case ALREADY_IN_QUEUE -> HttpStatus.CONFLICT;
          case NOT_IN_QUEUE -> HttpStatus.NOT_FOUND;
        };
    return ResponseEntity.status(status).body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
  }

  /** {@code @Valid}·{@code @RequestBody} 바인딩 후 Bean Validation 실패, 또는 폼 {@link BindException}. */
  @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
  public ResponseEntity<ErrorResponse> handleValidationException(BindException e) {
    String detail =
        e.getFieldErrors().stream()
            .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
            .collect(Collectors.joining(", "));
    if (detail.isEmpty()) {
      detail = "Invalid request";
    }
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, detail));
  }

  /** 컨트롤러 메서드 파라미터·제약({@code @NotBlank} 등) 검증 실패. */
  @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class})
  public ResponseEntity<ErrorResponse> handleMethodValidationException(Exception e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, e.getMessage()));
  }

  /** 필수 쿼리·요청 파라미터 누락. */
  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ErrorResponse> handleMissingParam(
      MissingServletRequestParameterException e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, e.getMessage()));
  }

  /**
   * 잘못된 인자(예: 음수 수량). 도메인 팩토리·값 객체에서 흔히 사용.
   *
   * <p>메시지를 그대로 응답에 실어내므로, 내부 구현 노출이 걱정되면 상위에서 {@link ApiException}으로 감싼다.
   */
  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, e.getMessage()));
  }

  /**
   * 객체 상태가 연산을 허용하지 않을 때(예: 재고 복원 시 총량 초과). {@link
   * com.flashticket.domain.inventory.Stock#restore(int)} 등 도메인 경로에서 발생할 수 있다.
   */
  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, e.getMessage()));
  }

  /**
   * DB 무결성 위반. 예외 메시지 문자열에 의존하지 않고 {@linkplain Throwable#getCause() 원인 체인}에서 Hibernate {@link
   * org.hibernate.exception.ConstraintViolationException} 또는 JDBC {@link SQLException#getSQLState()
   * SQLState} {@code 23505}(PostgreSQL 등 유니크 위반)을 보면 {@link ErrorCode#DUPLICATE_INVENTORY}로 응답한다.
   */
  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
      DataIntegrityViolationException e) {
    log.warn("Data integrity violation", e);
    if (isLikelyUniqueConstraintViolation(e)) {
      return ResponseEntity.status(HttpStatus.CONFLICT)
          .body(ErrorResponse.of(ErrorCode.DUPLICATE_INVENTORY, "Duplicate resource"));
    }
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, "Data constraint violation"));
  }

  /** 유니크/중복 키 위반으로 보이는 경우만 true. DB·드라이버에 따라 누락될 수 있어 필요 시 SQLState·예외 타입을 보강한다. */
  private static boolean isLikelyUniqueConstraintViolation(DataIntegrityViolationException e) {
    for (Throwable t = e; t != null; t = t.getCause()) {
      if (t instanceof org.hibernate.exception.ConstraintViolationException) {
        return true;
      }
      if (t instanceof SQLException se && "23505".equals(se.getSQLState())) {
        return true;
      }
    }
    return false;
  }

  /** {@code Optional#get} 등 JDK 관용구와 호환. */
  @ExceptionHandler(NoSuchElementException.class)
  public ResponseEntity<ErrorResponse> handleNotFound(NoSuchElementException e) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(ErrorResponse.of(ErrorCode.NOT_FOUND, e.getMessage()));
  }

  /** 위 어떤 핸들러에도 걸리지 않은 예외. 스택은 로그에만 남긴다. */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleUnhandled(Exception e) {
    log.error("Unhandled exception", e);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR, "Internal error"));
  }
}
