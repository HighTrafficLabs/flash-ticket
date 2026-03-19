package com.flashticket.application.service.event;

import com.flashticket.application.port.in.event.CreateEventUseCase;
import com.flashticket.application.port.in.event.GetEventUseCase;
import com.flashticket.application.port.in.event.ListEventsUseCase;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.Event;
import java.util.NoSuchElementException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/**
 * Event 유즈케이스 구현체.
 *
 * <p>도메인 모델을 생성·조회하고, 영속성 포트를 통해 저장소와 통신한다.
 */
@Service
public class EventService implements CreateEventUseCase, GetEventUseCase, ListEventsUseCase {

  private final EventRepositoryPort eventRepositoryPort;

  public EventService(EventRepositoryPort eventRepositoryPort) {
    this.eventRepositoryPort = eventRepositoryPort;
  }

  @Override
  public Event createEvent(CreateEventCommand command) {
    Event event =
        Event.create(
            command.title(),
            command.description(),
            command.startAt(),
            command.endAt(),
            command.status());
    return eventRepositoryPort.save(event);
  }

  @Override
  public Event getEvent(Long eventId) {
    return eventRepositoryPort
        .findById(eventId)
        .orElseThrow(() -> new NoSuchElementException("Event not found: " + eventId));
  }

  @Override
  public Page<Event> listEvents(Pageable pageable) {
    return eventRepositoryPort.findAll(pageable);
  }
}
