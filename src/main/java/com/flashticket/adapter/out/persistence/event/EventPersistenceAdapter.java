package com.flashticket.adapter.out.persistence.event;

import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.Event;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Event 도메인의 JPA 기반 영속성 어댑터.
 *
 * <p>애플리케이션 계층의 {@link EventRepositoryPort}를 구현하여 JPA 리포지토리를 통해 DB에 접근한다.
 */
@Component
public class EventPersistenceAdapter implements EventRepositoryPort {

  private final EventJpaRepository eventJpaRepository;

  public EventPersistenceAdapter(EventJpaRepository eventJpaRepository) {
    this.eventJpaRepository = eventJpaRepository;
  }

  @Override
  public Event save(Event event) {
    EventJpaEntity entity = EventJpaEntity.fromDomain(event);
    EventJpaEntity saved = eventJpaRepository.save(entity);
    return saved.toDomain();
  }

  @Override
  public Optional<Event> findById(Long id) {
    return eventJpaRepository.findById(id).map(EventJpaEntity::toDomain);
  }
}
