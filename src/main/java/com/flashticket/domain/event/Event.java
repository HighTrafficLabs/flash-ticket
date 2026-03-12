package com.flashticket.domain.event;

import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * 이벤트 도메인 모델.
 *
 * <p>제목, 설명, 시작·종료 시각, 상태를 가진 엔티티로, 생성 시 기본적인 유효성(제목 공백 불가, 종료 시각은 시작 시각 이후)을 보장한다.
 */
public class Event {

  private final Long id;
  private final String title;
  private final String description;
  private final ZonedDateTime startAt;
  private final ZonedDateTime endAt;
  private final EventStatus status;

  private Event(
      Long id,
      String title,
      String description,
      ZonedDateTime startAt,
      ZonedDateTime endAt,
      EventStatus status) {
    this.id = id;
    this.title = title;
    this.description = description;
    this.startAt = startAt;
    this.endAt = endAt;
    this.status = status;
  }

  /**
   * 새로운 이벤트를 생성한다.
   *
   * @param title 이벤트 제목 (공백 불가)
   * @param description 이벤트 설명 (선택)
   * @param startAt 이벤트 시작 시각
   * @param endAt 이벤트 종료 시각 (시작 시각 이후여야 함)
   * @param status 이벤트 상태
   * @return 생성된 {@link Event}
   * @throws IllegalArgumentException 제목이 비어 있거나 종료 시각이 시작 시각 이전인 경우
   * @throws NullPointerException 시작 시각, 종료 시각, 상태가 null 인 경우
   */
  public static Event create(
      String title,
      String description,
      ZonedDateTime startAt,
      ZonedDateTime endAt,
      EventStatus status) {
    if (title == null || title.trim().isEmpty()) {
      throw new IllegalArgumentException("title must not be blank");
    }
    Objects.requireNonNull(startAt, "startAt must not be null");
    Objects.requireNonNull(endAt, "endAt must not be null");
    Objects.requireNonNull(status, "status must not be null");

    if (!endAt.isAfter(startAt)) {
      throw new IllegalArgumentException("endAt must be after startAt");
    }

    return new Event(null, title.trim(), description, startAt, endAt, status);
  }

  /**
   * 이미 저장된 이벤트를 복원한다.
   *
   * @param id 이벤트 ID
   * @param title 이벤트 제목
   * @param description 이벤트 설명
   * @param startAt 이벤트 시작 시각
   * @param endAt 이벤트 종료 시각
   * @param status 이벤트 상태
   * @return 복원된 {@link Event}
   */
  public static Event reconstitute(
      Long id,
      String title,
      String description,
      ZonedDateTime startAt,
      ZonedDateTime endAt,
      EventStatus status) {
    return new Event(id, title, description, startAt, endAt, status);
  }

  /**
   * 현재 이벤트에 ID를 부여한 새 인스턴스를 반환한다.
   *
   * <p>저장 전 Snowflake 등 애플리케이션 생성 ID를 부여할 때 사용한다.
   *
   * @param id 부여할 이벤트 ID
   * @return ID가 부여된 새 {@link Event}
   */
  public Event withId(long id) {
    return new Event(id, this.title, this.description, this.startAt, this.endAt, this.status);
  }

  /** 이벤트 ID. 아직 저장 전이면 null 일 수 있다. */
  public Long getId() {
    return id;
  }

  /** 이벤트 제목. */
  public String getTitle() {
    return title;
  }

  /** 이벤트 설명. */
  public String getDescription() {
    return description;
  }

  /** 이벤트 시작 시각. */
  public ZonedDateTime getStartAt() {
    return startAt;
  }

  /** 이벤트 종료 시각. */
  public ZonedDateTime getEndAt() {
    return endAt;
  }

  /** 이벤트 상태. */
  public EventStatus getStatus() {
    return status;
  }
}
