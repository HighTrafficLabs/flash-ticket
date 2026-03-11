package com.flashticket.adapter.out.persistence.event;

import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.ZonedDateTime;

/**
 * Event 도메인의 JPA 엔티티 표현.
 *
 * <p>도메인 모델 {@link Event}와의 변환만 담당하며, 비즈니스 로직은 포함하지 않는다.
 */
@Entity
@Table(name = "events")
public class EventJpaEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private String title;

  @Column(columnDefinition = "text")
  private String description;

  @Column(name = "start_at", nullable = false)
  private ZonedDateTime startAt;

  @Column(name = "end_at", nullable = false)
  private ZonedDateTime endAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EventStatus status;

  protected EventJpaEntity() {
    // for JPA
  }

  private EventJpaEntity(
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
   * 도메인 모델에서 엔티티로 변환한다.
   *
   * @param event 도메인 이벤트
   * @return JPA 엔티티
   */
  public static EventJpaEntity fromDomain(Event event) {
    return new EventJpaEntity(
        null,
        event.getTitle(),
        event.getDescription(),
        event.getStartAt(),
        event.getEndAt(),
        event.getStatus());
  }

  /**
   * 엔티티를 도메인 모델로 변환한다.
   *
   * @return 도메인 이벤트
   */
  public Event toDomain() {
    return Event.create(title, description, startAt, endAt, status);
  }

  public Long getId() {
    return id;
  }
}
