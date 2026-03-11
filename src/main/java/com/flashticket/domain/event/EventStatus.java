package com.flashticket.domain.event;

/**
 * 이벤트 노출 및 운영 상태.
 *
 * <ul>
 *   <li>{@link #DRAFT}: 아직 공개되지 않은 초안 상태
 *   <li>{@link #PUBLISHED}: 판매·노출 중인 상태
 *   <li>{@link #CANCELED}: 이벤트가 취소된 상태
 * </ul>
 */
public enum EventStatus {
  DRAFT,
  PUBLISHED,
  CANCELED
}
