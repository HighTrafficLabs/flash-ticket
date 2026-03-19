package com.flashticket.adapter.in.web.event;

import com.flashticket.adapter.in.web.event.dto.EventCreateRequest;
import com.flashticket.adapter.in.web.event.dto.EventResponse;
import com.flashticket.application.port.in.event.CreateEventUseCase;
import com.flashticket.application.port.in.event.CreateEventUseCase.CreateEventCommand;
import com.flashticket.application.port.in.event.GetEventUseCase;
import com.flashticket.application.port.in.event.ListEventsUseCase;
import com.flashticket.domain.event.Event;
import java.net.URI;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Event REST 컨트롤러.
 *
 * <p>이벤트 생성, 단건 조회, 목록 조회 HTTP 엔드포인트를 제공한다.
 */
@RestController
@RequestMapping("/api/v1/events")
@Validated
public class EventController {

  private final CreateEventUseCase createEventUseCase;
  private final GetEventUseCase getEventUseCase;
  private final ListEventsUseCase listEventsUseCase;

  public EventController(
      CreateEventUseCase createEventUseCase,
      GetEventUseCase getEventUseCase,
      ListEventsUseCase listEventsUseCase) {
    this.createEventUseCase = createEventUseCase;
    this.getEventUseCase = getEventUseCase;
    this.listEventsUseCase = listEventsUseCase;
  }

  @PostMapping
  public ResponseEntity<EventResponse> createEvent(
      @RequestBody @Validated EventCreateRequest request) {
    CreateEventCommand command =
        new CreateEventCommand(
            request.title(),
            request.description(),
            request.startAt(),
            request.endAt(),
            request.status());

    Event created = createEventUseCase.createEvent(command);
    URI location = URI.create("/api/v1/events/" + created.getId());
    return ResponseEntity.created(location).body(EventResponse.from(created));
  }

  @GetMapping("/{eventId}")
  public ResponseEntity<EventResponse> getEvent(@PathVariable Long eventId) {
    Event event = getEventUseCase.getEvent(eventId);
    return ResponseEntity.ok(EventResponse.from(event));
  }

  private static final int MAX_PAGE_SIZE = 100;

  @GetMapping
  public ResponseEntity<Page<EventResponse>> listEvents(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    if (page < 0) {
      throw new IllegalArgumentException("page must be >= 0");
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
    }
    Page<EventResponse> events =
        listEventsUseCase.listEvents(PageRequest.of(page, size)).map(EventResponse::from);
    return ResponseEntity.ok(events);
  }
}
