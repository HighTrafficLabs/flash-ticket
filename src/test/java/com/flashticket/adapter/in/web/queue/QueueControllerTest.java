package com.flashticket.adapter.in.web.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.times;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.flashticket.application.port.in.queue.LeaveQueueUseCase;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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

  @MockitoBean private LeaveQueueUseCase leaveQueueUseCase;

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
        .andExpect(jsonPath("$.eventId").isString())
        .andExpect(jsonPath("$.eventId").value("10"))
        .andExpect(jsonPath("$.userId").isString())
        .andExpect(jsonPath("$.userId").value("1"))
        .andExpect(jsonPath("$.status").value("WAITING"))
        .andExpect(jsonPath("$.rank").value(5))
        .andExpect(jsonPath("$.enteredAt").exists());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"eventId\":\"793773077711290368\",\"userId\":\"9007199254740993\"}",
        "{\"eventId\":793773077711290368,\"userId\":9007199254740993}",
      })
  @DisplayName("POST /api/v1/queue/enter 는 2^53 을 넘는 ID 를 문자열·숫자 어느 쪽으로 받아도 그대로 처리한다")
  void enter_acceptsStringAndNumericIds(String body) throws Exception {
    long eventId = 793773077711290368L;
    long userId = 9007199254740993L;
    given(enterQueueUseCase.enter(eq(new EnterQueueCommand(eventId, userId))))
        .willReturn(QueueEntry.create(eventId, userId).withRank(0L));

    mockMvc
        .perform(post("/api/v1/queue/enter").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.eventId").value("793773077711290368"))
        .andExpect(jsonPath("$.userId").value("9007199254740993"));
  }

  @ParameterizedTest
  @CsvSource({"EVENT_NOT_ON_SALE, 409", "QUEUE_UNAVAILABLE, 503"})
  @DisplayName("POST /api/v1/queue/enter 는 판매 전 이벤트면 409, 저장소 장애면 503 을 반환한다")
  void enter_whenRejected_mapsErrorCodeToStatus(ErrorCode errorCode, int expectedStatus)
      throws Exception {
    given(enterQueueUseCase.enter(eq(new EnterQueueCommand(10L, 1L))))
        .willThrow(new ApiException(errorCode, "rejected"));

    mockMvc
        .perform(
            post("/api/v1/queue/enter")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"eventId":10,"userId":1}
                    """))
        .andExpect(status().is(expectedStatus))
        .andExpect(jsonPath("$.code").value(errorCode.name()));
  }

  @Test
  @DisplayName("POST /api/v1/queue/enter 는 이벤트가 없으면 404 를 반환한다")
  void enter_whenEventMissing_returns404() throws Exception {
    given(enterQueueUseCase.enter(eq(new EnterQueueCommand(10L, 1L))))
        .willThrow(new NoSuchElementException("Event not found: 10"));

    mockMvc
        .perform(
            post("/api/v1/queue/enter")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"eventId":10,"userId":1}
                    """))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  @DisplayName("DELETE /api/v1/queue 는 대기열에서 제거하고 본문 없이 204 를 반환한다")
  void leave_returns204() throws Exception {
    mockMvc
        .perform(delete("/api/v1/queue").param("eventId", "10").param("userId", "1"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    then(leaveQueueUseCase).should().leave(10L, 1L);
  }

  @Test
  @DisplayName("DELETE /api/v1/queue 는 저장소 장애면 503, 파라미터가 빠지거나 0 이하면 400 을 반환한다")
  void leave_whenFailed_returnsError() throws Exception {
    willThrow(new ApiException(ErrorCode.QUEUE_UNAVAILABLE, "down"))
        .given(leaveQueueUseCase)
        .leave(10L, 1L);

    mockMvc
        .perform(delete("/api/v1/queue").param("eventId", "10").param("userId", "1"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("QUEUE_UNAVAILABLE"));
    mockMvc
        .perform(delete("/api/v1/queue").param("eventId", "10"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(delete("/api/v1/queue").param("eventId", "10").param("userId", "0"))
        .andExpect(status().isBadRequest());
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

  @Test
  @DisplayName("GET /api/v1/queue/stream 는 대기열에 없으면 queue-error 를 보내고 바로 종료한다")
  void stream_whenNotInQueue_sendsQueueErrorAndCompletes() throws Exception {
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willThrow(new ApiException(ErrorCode.NOT_IN_QUEUE, "Not in queue"));

    assertThat(streamBody()).contains("event:queue-error", "NOT_IN_QUEUE");
    then(checkQueuePositionUseCase).should().checkStatus(10L, 1L);
  }

  @Test
  @DisplayName("GET /api/v1/queue/stream 는 저장소 장애가 연속 2번까지면 끊지 않고, 한 번 성공하면 다시 센다")
  void stream_whenBrieflyUnavailable_keepsPolling() throws Exception {
    ApiException unavailable = new ApiException(ErrorCode.QUEUE_UNAVAILABLE, "down");
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willThrow(unavailable, unavailable)
        .willReturn(new QueueStatusResult(QueueStatus.WAITING, new QueuePosition(2L, 40L, 60L)))
        .willThrow(unavailable, unavailable)
        .willReturn(new QueueStatusResult(QueueStatus.ELIGIBLE, null));

    assertThat(streamBody()).contains("WAITING", "ELIGIBLE").doesNotContain("queue-error");
  }

  @Test
  @DisplayName("GET /api/v1/queue/stream 는 저장소 장애가 연속 3번이면 queue-error 를 보내고 종료한다")
  void stream_whenUnavailableThreeTimes_sendsQueueErrorAndCompletes() throws Exception {
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willThrow(new ApiException(ErrorCode.QUEUE_UNAVAILABLE, "down"));

    assertThat(streamBody()).containsOnlyOnce("event:queue-error").contains("QUEUE_UNAVAILABLE");
    then(checkQueuePositionUseCase).should(times(3)).checkStatus(10L, 1L);
  }

  @Test
  @DisplayName("GET /api/v1/queue/stream 는 EventSource 요청이라도 숫자가 아닌 ID 면 400 으로 거절한다")
  void stream_whenIdNotNumeric_returns400() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/queue/stream")
                .param("eventId", "abc")
                .param("userId", "1")
                .accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isBadRequest());
  }

  /** 스트림이 끝날 때까지 받은 본문 전체를 반환한다. */
  private String streamBody() throws Exception {
    MvcResult mvcResult =
        mockMvc
            .perform(get("/api/v1/queue/stream").param("eventId", "10").param("userId", "1"))
            .andExpect(request().asyncStarted())
            .andReturn();
    return mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
