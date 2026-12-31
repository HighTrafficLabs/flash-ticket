package com.flashticket.adapter.in.web.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.support.EventFixture;
import com.flashticket.support.IntegrationTest;
import com.redis.testcontainers.RedisContainer;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 연결돼 있던 Redis가 운영 중에 사라졌을 때의 대기열 API 응답을 검증한다.
 *
 * <p>처음부터 연결이 안 되는 경우와 달리, 끊긴 연결에 보낸 명령은 재연결을 기다리다 타임아웃으로 실패한다. 컨테이너를 실제로 내리므로 컨텍스트를 재사용하지 않는다.
 */
@IntegrationTest
@AutoConfigureMockMvc
@DirtiesContext
class QueueRedisConnectionLostTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private EventRepositoryPort eventRepositoryPort;
  @Autowired private RedisContainer redisContainer;

  @Test
  @DisplayName("운영 중 Redis가 끊기면 진입·상태 조회·이탈은 오래 매달리지 않고 503 을 반환한다")
  void whenRedisStops_returns503WithinBound() throws Exception {
    Long eventId = eventRepositoryPort.save(EventFixture.event(EventStatus.PUBLISHED)).getId();
    mockMvc.perform(enter(eventId, 1L)).andExpect(status().isCreated());

    redisContainer.stop();

    assertUnavailableWithinBound(
        get("/api/v1/queue/status").param("eventId", eventId.toString()).param("userId", "1"));
    assertUnavailableWithinBound(enter(eventId, 2L));
    assertUnavailableWithinBound(
        delete("/api/v1/queue").param("eventId", eventId.toString()).param("userId", "1"));
  }

  private void assertUnavailableWithinBound(MockHttpServletRequestBuilder request)
      throws Exception {
    Instant start = Instant.now();
    int status = mockMvc.perform(request).andReturn().getResponse().getStatus();
    Duration elapsed = Duration.between(start, Instant.now());

    assertThat(status).isEqualTo(503);
    assertThat(elapsed).isLessThan(Duration.ofSeconds(10));
  }

  private static MockHttpServletRequestBuilder enter(Long eventId, Long userId) {
    return post("/api/v1/queue/enter")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"eventId\":%d,\"userId\":%d}".formatted(eventId, userId));
  }
}
