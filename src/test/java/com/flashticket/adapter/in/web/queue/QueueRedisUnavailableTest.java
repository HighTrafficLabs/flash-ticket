package com.flashticket.adapter.in.web.queue;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.support.EventFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Redis에 연결할 수 없을 때의 대기열 API 응답을 검증한다.
 *
 * <p>PostgreSQL만 컨테이너로 띄우고 Redis는 아무도 듣지 않는 포트를 가리키게 한다.
 */
@SpringBootTest(properties = {"spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1"})
@AutoConfigureMockMvc
@ActiveProfiles("integration-test")
class QueueRedisUnavailableTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private EventRepositoryPort eventRepositoryPort;

  private Long eventId;

  @BeforeEach
  void createEvent() {
    eventId = eventRepositoryPort.save(EventFixture.event(EventStatus.PUBLISHED)).getId();
  }

  @Test
  @DisplayName("Redis 장애 중 진입 요청은 409가 아니라 503 QUEUE_UNAVAILABLE 을 반환한다")
  void enter_whenRedisDown_returns503() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/queue/enter")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"eventId":%d,"userId":1}
                    """
                        .formatted(eventId)))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("QUEUE_UNAVAILABLE"));
  }

  @Test
  @DisplayName("Redis 장애 중 진입 요청은 DB에서 이벤트를 찾지 않으므로 없는 이벤트여도 404가 아니라 503 을 반환한다")
  void enter_whenRedisDown_doesNotReachDatabase() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/queue/enter")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"eventId":999,"userId":1}
                    """))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("QUEUE_UNAVAILABLE"));
  }

  @Test
  @DisplayName("Redis 장애 중 상태 조회는 404가 아니라 503 QUEUE_UNAVAILABLE 을 반환한다")
  void status_whenRedisDown_returns503() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/queue/status").param("eventId", eventId.toString()).param("userId", "1"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("QUEUE_UNAVAILABLE"));
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class PostgresOnlyConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgresContainer() {
      return new PostgreSQLContainer<>("postgres:16-alpine");
    }
  }
}
