package com.flashticket.application.port.out;

/**
 * 애플리케이션 수준 유일 식별자 생성 포트.
 *
 * <p>Snowflake 등 분산 환경에서도 충돌 없이 시간순 정렬 가능한 ID를 생성한다. Event, Reservation,
 * Order 등 엔티티 저장 전 ID 부여에 사용한다.
 */
public interface IdGeneratorPort {

  /**
   * 다음 유일 ID를 생성한다.
   *
   * @return 64비트 유일 ID (양수)
   */
  long nextId();
}
