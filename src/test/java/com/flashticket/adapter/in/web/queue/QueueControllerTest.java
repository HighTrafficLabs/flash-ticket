package com.flashticket.adapter.in.web.queue;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase.QueueStatusResult;
import com.flashticket.application.port.in.queue.EnterQueueUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase.EnterQueueCommand;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(QueueController.class)
@TestPropertySource(
    properties = {
      "app.queue.sse.poll-interval-ms=30",
      "app.queue.sse.timeout-ms=5000",
    })
class QueueControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private EnterQueueUseCase enterQueueUseCase;

  @MockitoBean private CheckQueuePositionUseCase checkQueuePositionUseCase;

  @Test
  @DisplayName("POST /api/v1/queue/enter 는 대기열에 진입하고 201 과 Location 을 반환한다")
  void enter_createsEntry_returns201() throws Exception {
    QueueEntry entry = QueueEntry.create(10L, 1L).withRank(5L);
    given(enterQueueUseCase.enter(eq(new EnterQueueCommand(10L, 1L)))).willReturn(entry);

    mockMvc
        .perform(
            post("/api/v1/queue/enter")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"eventId":10,"userId":1}
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/queue/status?eventId=10&userId=1"))
        .andExpect(jsonPath("$.eventId").value(10))
        .andExpect(jsonPath("$.userId").value(1))
        .andExpect(jsonPath("$.status").value("WAITING"))
        .andExpect(jsonPath("$.rank").value(5))
        .andExpect(jsonPath("$.enteredAt").exists());
  }

  @Test
  @DisplayName("POST /api/v1/queue/enter 는 이미 대기 중이면 409 를 반환한다")
  void enter_whenAlreadyInQueue_returns409() throws Exception {
    given(enterQueueUseCase.enter(eq(new EnterQueueCommand(10L, 1L))))
        .willThrow(new ApiException(ErrorCode.ALREADY_IN_QUEUE, "Already in queue"));

    mockMvc
        .perform(
            post("/api/v1/queue/enter")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"eventId":10,"userId":1}
                    """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ALREADY_IN_QUEUE"));
  }

  @Test
  @DisplayName("GET /api/v1/queue/status 는 WAITING 이면 순번 정보를 반환한다")
  void status_whenWaiting_returnsRank() throws Exception {
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willReturn(new QueueStatusResult(QueueStatus.WAITING, new QueuePosition(2L, 40L, 60L)));

    mockMvc
        .perform(
            get("/api/v1/queue/status")
                .param("eventId", "10")
                .param("userId", "1")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("WAITING"))
        .andExpect(jsonPath("$.rank").value(2))
        .andExpect(jsonPath("$.totalWaiting").value(40))
        .andExpect(jsonPath("$.estimatedWaitSeconds").value(60));
  }

  @Test
  @DisplayName("GET /api/v1/queue/status 는 ELIGIBLE 이면 순번 필드는 null 이다")
  void status_whenEligible_returnsWithoutPosition() throws Exception {
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willReturn(new QueueStatusResult(QueueStatus.ELIGIBLE, null));

    mockMvc
        .perform(
            get("/api/v1/queue/status")
                .param("eventId", "10")
                .param("userId", "1")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ELIGIBLE"))
        .andExpect(jsonPath("$.rank").value(nullValue()))
        .andExpect(jsonPath("$.totalWaiting").value(nullValue()));
  }

  @Test
  @DisplayName("GET /api/v1/queue/status 는 대기열에 없으면 404 를 반환한다")
  void status_whenNotInQueue_returns404() throws Exception {
    given(checkQueuePositionUseCase.checkStatus(99L, 1L))
        .willThrow(new ApiException(ErrorCode.NOT_IN_QUEUE, "Not in queue"));

    mockMvc
        .perform(
            get("/api/v1/queue/status")
                .param("eventId", "99")
                .param("userId", "1")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_IN_QUEUE"));
  }

  @Test
  @DisplayName("GET /api/v1/queue/stream 는 ELIGIBLE 이 되면 SSE 로 status 이벤트 후 종료한다")
  void stream_whenEligible_sendsEventAndCompletes() throws Exception {
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willReturn(new QueueStatusResult(QueueStatus.ELIGIBLE, null));

    MvcResult mvcResult =
        mockMvc
            .perform(
                get("/api/v1/queue/stream")
                    .param("eventId", "10")
                    .param("userId", "1")
                    .accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("event:status")));
  }
}
