package com.flashticket.application.service.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.flashticket.application.port.in.event.CreateEventUseCase.CreateEventCommand;
import com.flashticket.application.port.out.event.EventCachePort;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * {@link EventService} 유즈케이스 구현 테스트.
 *
 * <p>EventRepositoryPort를 목으로 두고 도메인 로직 위임과 예외 처리를 검증한다.
 */
class EventServiceTest {

  @Mock private EventRepositoryPort eventRepositoryPort;

  @Mock private EventCachePort eventCachePort;

  private EventService eventService;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    eventService = new EventService(eventRepositoryPort, eventCachePort);
  }

  @Test
  @DisplayName("CreateEventCommand로 이벤트를 생성하면 도메인 팩토리를 거쳐 리포지토리에 저장된다")
  void createEvent_savesViaRepository() {
    ZonedDateTime startAt = ZonedDateTime.now().plusDays(1);
    ZonedDateTime endAt = startAt.plusHours(2);
    CreateEventCommand command =
        new CreateEventCommand("콘서트", "설명", startAt, endAt, EventStatus.PUBLISHED);

    Event saved = Event.create("콘서트", "설명", startAt, endAt, EventStatus.PUBLISHED);
    given(eventRepositoryPort.save(org.mockito.ArgumentMatchers.any(Event.class)))
        .willReturn(saved);

    Event result = eventService.createEvent(command);

    then(eventRepositoryPort).should().save(org.mockito.ArgumentMatchers.any(Event.class));
    assertThat(result.getTitle()).isEqualTo("콘서트");
    assertThat(result.getStatus()).isEqualTo(EventStatus.PUBLISHED);
  }

  @Test
  @DisplayName("이벤트 조회 시 캐시 히트이면 DB를 조회하지 않는다")
  void getEvent_whenCacheHit_skipsDb() {
    Event cached =
        Event.reconstitute(
            1L,
            "콘서트",
            "설명",
            ZonedDateTime.now().plusDays(1),
            ZonedDateTime.now().plusDays(1).plusHours(2),
            EventStatus.PUBLISHED);
    given(eventCachePort.findById(1L)).willReturn(Optional.of(cached));

    Event result = eventService.getEvent(1L);

    assertThat(result).isSameAs(cached);
    then(eventRepositoryPort).shouldHaveNoInteractions();
  }

  @Test
  @DisplayName("이벤트 조회 시 캐시 미스이면 DB 조회 후 캐시에 저장한다")
  void getEvent_whenCacheMiss_fetchesDbAndPopulatesCache() {
    Event dbEvent =
        Event.reconstitute(
            1L,
            "콘서트",
            "설명",
            ZonedDateTime.now().plusDays(1),
            ZonedDateTime.now().plusDays(1).plusHours(2),
            EventStatus.PUBLISHED);
    given(eventCachePort.findById(1L)).willReturn(Optional.empty());
    given(eventRepositoryPort.findById(1L)).willReturn(Optional.of(dbEvent));

    Event result = eventService.getEvent(1L);

    assertThat(result).isSameAs(dbEvent);
    then(eventCachePort).should().put(dbEvent);
  }

  @Test
  @DisplayName("이벤트 ID로 조회 시 캐시·DB 모두 없으면 NoSuchElementException을 던진다")
  void getEvent_whenNotExists_throws() {
    given(eventCachePort.findById(99L)).willReturn(Optional.empty());
    given(eventRepositoryPort.findById(99L)).willReturn(Optional.empty());

    assertThatThrownBy(() -> eventService.getEvent(99L))
        .isInstanceOf(NoSuchElementException.class)
        .hasMessageContaining("99");
  }

  @Test
  @DisplayName("이벤트 목록을 페이지 단위로 조회하면 리포지토리에 위임한다")
  void listEvents_delegatesToRepository() {
    Event event =
        Event.create(
            "콘서트",
            "설명",
            ZonedDateTime.now().plusDays(1),
            ZonedDateTime.now().plusDays(1).plusHours(2),
            EventStatus.PUBLISHED);
    Pageable pageable = PageRequest.of(0, 20);
    Page<Event> page = new PageImpl<>(List.of(event), pageable, 1);
    given(eventRepositoryPort.findAll(pageable)).willReturn(page);

    Page<Event> result = eventService.listEvents(pageable);

    assertThat(result.getContent()).hasSize(1);
    assertThat(result.getContent().get(0).getTitle()).isEqualTo("콘서트");
    then(eventRepositoryPort).should().findAll(pageable);
  }
}
