package com.flashticket.adapter.in.web.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.application.port.in.event.CreateEventUseCase;
import com.flashticket.application.port.in.event.CreateEventUseCase.CreateEventCommand;
import com.flashticket.application.port.in.event.GetEventUseCase;
import com.flashticket.application.port.in.event.ListEventsUseCase;
import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(EventController.class)
class EventControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CreateEventUseCase createEventUseCase;

  @MockitoBean private GetEventUseCase getEventUseCase;

  @MockitoBean private ListEventsUseCase listEventsUseCase;

  @Test
  @DisplayName("POST /api/v1/events 는 이벤트를 생성하고 Location 헤더와 응답 본문을 반환한다")
  void createEvent_createsAndReturnsResponse() throws Exception {
    ZonedDateTime startAt = ZonedDateTime.parse("2030-01-01T10:00:00Z");
    ZonedDateTime endAt = ZonedDateTime.parse("2030-01-01T12:00:00Z");
    Event created = Event.reconstitute(1L, "콘서트", "설명", startAt, endAt, EventStatus.PUBLISHED);
    given(
            createEventUseCase.createEvent(
                org.mockito.ArgumentMatchers.any(CreateEventCommand.class)))
        .willReturn(created);

    mockMvc
        .perform(
            post("/api/v1/events")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "title": "콘서트",
                      "description": "설명",
                      "startAt": "2030-01-01T10:00:00Z",
                      "endAt": "2030-01-01T12:00:00Z",
                      "status": "PUBLISHED"
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/events/1"))
        .andExpect(jsonPath("$.id").isString())
        .andExpect(jsonPath("$.id").value("1"))
        .andExpect(jsonPath("$.title").value("콘서트"))
        .andExpect(jsonPath("$.status").value("PUBLISHED"));

    ArgumentCaptor<CreateEventCommand> captor = ArgumentCaptor.forClass(CreateEventCommand.class);
    then(createEventUseCase).should().createEvent(captor.capture());
    CreateEventCommand command = captor.getValue();
    assertThat(command.title()).isEqualTo("콘서트");
    assertThat(command.status()).isEqualTo(EventStatus.PUBLISHED);
  }

  @Test
  @DisplayName("POST /api/v1/events 는 유효하지 않은 요청일 때 400과 ErrorResponse를 반환한다")
  void createEvent_whenInvalid_returnsBadRequest() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/events")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "title": " ",
                      "description": "설명",
                      "startAt": "2030-01-01T10:00:00Z",
                      "endAt": "2030-01-01T12:00:00Z",
                      "status": "PUBLISHED"
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").exists())
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("GET /api/v1/events/{id} 는 이벤트를 조회해 응답한다")
  void getEvent_returnsEvent() throws Exception {
    ZonedDateTime startAt = ZonedDateTime.parse("2030-01-01T10:00:00Z");
    ZonedDateTime endAt = ZonedDateTime.parse("2030-01-01T12:00:00Z");
    Event event = Event.reconstitute(1L, "콘서트", "설명", startAt, endAt, EventStatus.PUBLISHED);
    given(getEventUseCase.getEvent(1L)).willReturn(event);

    mockMvc
        .perform(get("/api/v1/events/1").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").isString())
        .andExpect(jsonPath("$.id").value("1"))
        .andExpect(jsonPath("$.title").value("콘서트"))
        .andExpect(jsonPath("$.status").value("PUBLISHED"));
  }

  @Test
  @DisplayName("GET /api/v1/events/{id} 는 존재하지 않을 때 404와 ErrorResponse를 반환한다")
  void getEvent_whenNotFound_returns404() throws Exception {
    given(getEventUseCase.getEvent(99L)).willThrow(new NoSuchElementException("Event not found"));

    mockMvc
        .perform(get("/api/v1/events/99").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("Event not found"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("GET /api/v1/events 는 이벤트 목록을 페이지 단위로 반환한다")
  void listEvents_returnsPagedResponse() throws Exception {
    ZonedDateTime startAt = ZonedDateTime.parse("2030-01-01T10:00:00Z");
    ZonedDateTime endAt = ZonedDateTime.parse("2030-01-01T12:00:00Z");
    Event event1 = Event.reconstitute(1L, "콘서트A", "설명A", startAt, endAt, EventStatus.PUBLISHED);
    Event event2 = Event.reconstitute(2L, "콘서트B", "설명B", startAt, endAt, EventStatus.DRAFT);
    PageImpl<Event> page = new PageImpl<>(List.of(event1, event2), PageRequest.of(0, 20), 2);
    given(listEventsUseCase.listEvents(org.mockito.ArgumentMatchers.any())).willReturn(page);

    mockMvc
        .perform(
            get("/api/v1/events")
                .param("page", "0")
                .param("size", "20")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].id").isString())
        .andExpect(jsonPath("$.content[0].id").value("1"))
        .andExpect(jsonPath("$.content[0].title").value("콘서트A"))
        .andExpect(jsonPath("$.content[1].id").value("2"))
        .andExpect(jsonPath("$.content[1].title").value("콘서트B"))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(1));
  }

  @Test
  @DisplayName("GET /api/v1/events 는 size가 100을 초과하면 400을 반환한다")
  void listEvents_whenSizeExceedsMax_returnsBadRequest() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/events")
                .param("page", "0")
                .param("size", "101")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  @DisplayName("GET /api/v1/events 는 page가 음수이면 400을 반환한다")
  void listEvents_whenPageNegative_returnsBadRequest() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/events")
                .param("page", "-1")
                .param("size", "20")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  @DisplayName("POST /api/v1/events 는 제목이 200자를 초과하면 400을 반환한다")
  void createEvent_whenTitleTooLong_returnsBadRequest() throws Exception {
    String longTitle = "A".repeat(201);
    mockMvc
        .perform(
            post("/api/v1/events")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "title": "%s",
                      "description": "설명",
                      "startAt": "2030-01-01T10:00:00Z",
                      "endAt": "2030-01-01T12:00:00Z",
                      "status": "PUBLISHED"
                    }
                    """
                        .formatted(longTitle)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }
}
