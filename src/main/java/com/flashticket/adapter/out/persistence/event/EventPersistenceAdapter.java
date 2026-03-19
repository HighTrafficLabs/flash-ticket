package com.flashticket.adapter.out.persistence.event;

import com.flashticket.application.port.out.IdGeneratorPort;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.Event;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * Event 도메인의 JPA 기반 영속성 어댑터.
 *
 * <p>애플리케이션 계층의 {@link EventRepositoryPort}를 구현하여 JPA 리포지토리를 통해 DB에 접근한다. 신규 저장 시 {@link
 * IdGeneratorPort}(Snowflake)로 ID를 부여한다.
 */
@Component
public class EventPersistenceAdapter implements EventRepositoryPort {

  private final EventJpaRepository eventJpaRepository;
  private final IdGeneratorPort idGeneratorPort;

  public EventPersistenceAdapter(
      EventJpaRepository eventJpaRepository, IdGeneratorPort idGeneratorPort) {
    this.eventJpaRepository = eventJpaRepository;
    this.idGeneratorPort = idGeneratorPort;
  }

  @Override
  public Event save(Event event) {
    Event toSave = event;
    if (event.getId() == null) {
      toSave = event.withId(idGeneratorPort.nextId());
    }
    EventJpaEntity entity = EventJpaEntity.fromDomain(toSave);
    EventJpaEntity saved = eventJpaRepository.save(entity);
    return saved.toDomain();
  }

  @Override
  public Optional<Event> findById(Long id) {
    return eventJpaRepository.findById(id).map(EventJpaEntity::toDomain);
  }

  @Override
  public Page<Event> findAll(Pageable pageable) {
    return eventJpaRepository.findAll(pageable).map(EventJpaEntity::toDomain);
  }
}
