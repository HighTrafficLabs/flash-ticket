package com.flashticket.adapter.in.web.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.flashticket.adapter.in.scheduler.QueuePromotionScheduler;
import com.flashticket.support.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 대기열 E2E 통합 테스트.
 *
 * <p>실제 서버 포트로 HTTP 요청을 보내 이벤트 생성 → 진입 → 순번 확인 → 통과 → SSE 종료까지의 흐름을 검증한다. 통과 처리는 스케줄러를 직접 호출해 시점을
 * 고정한다.
 */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "app.queue.sse.poll-interval-ms=50")
@ActiveProfiles("integration-test")
@Import(TestcontainersConfig.class)
@Timeout(60)
class QueueFlowIntegrationTest {

  private static final long JS_MAX_SAFE_INTEGER = 9_007_199_254_740_991L;

  @LocalServerPort private int port;
  @Autowired private QueuePromotionScheduler queuePromotionScheduler;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private StringRedisTemplate redisTemplate;

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @Test
  @DisplayName("이벤트 생성 → 진입 → 순번 확인 → 통과 → SSE ELIGIBLE 수신 → 이탈 E2E 흐름")
  void enterWaitAdmitLeave() throws Exception {
    String eventId = createEvent("PUBLISHED");
    assertThat(Long.parseLong(eventId)).isGreaterThan(JS_MAX_SAFE_INTEGER);

    // 1. 진입: 요청의 ID는 문자열과 숫자를 모두 받는다
    HttpResponse<String> first = enter("\"" + eventId + "\"", "\"1\"");
    HttpResponse<String> second = enter(eventId, "2");
    assertThat(first.statusCode()).isEqualTo(201);
    assertThat(JsonPath.<Object>read(first.body(), "$.eventId")).isEqualTo(eventId);
    assertThat(JsonPath.<Object>read(first.body(), "$.rank")).isEqualTo(0);
    assertThat(second.statusCode()).isEqualTo(201);
    assertThat(JsonPath.<Object>read(second.body(), "$.rank")).isEqualTo(1);

    // 2. 순번 확인
    HttpResponse<String> waiting = send(get("/api/v1/queue/status" + query(eventId, 2)));
    assertThat(waiting.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<Object>read(waiting.body(), "$.status")).isEqualTo("WAITING");
    assertThat(JsonPath.<Object>read(waiting.body(), "$.rank")).isEqualTo(1);
    assertThat(JsonPath.<Object>read(waiting.body(), "$.totalWaiting")).isEqualTo(2);

    // 3. SSE로 WAITING을 받은 것을 확인한 뒤 통과시키면, ELIGIBLE을 마지막으로 스트림이 닫힌다
    HttpResponse<Stream<String>> stream =
        httpClient.send(get("/api/v1/queue/stream" + query(eventId, 2)), BodyHandlers.ofLines());
    try (Stream<String> lines = stream.body()) {
      Iterator<String> events =
          lines.filter(line -> line.startsWith("data:")).map(line -> line.substring(5)).iterator();
      assertThat(JsonPath.<Object>read(events.next(), "$.status")).isEqualTo("WAITING");

      queuePromotionScheduler.promoteWaitingUsers();

      String last = null;
      while (events.hasNext()) {
        last = events.next();
      }
      assertThat(JsonPath.<Object>read(last, "$.status")).isEqualTo("ELIGIBLE");
    }

    // 4. 통과한 사용자는 다시 진입할 수 없고, 나가면 대기열에서 사라진다
    HttpResponse<String> duplicate = enter(eventId, "1");
    assertThat(duplicate.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<Object>read(duplicate.body(), "$.code")).isEqualTo("ALREADY_IN_QUEUE");
    for (int attempt = 0; attempt < 2; attempt++) {
      HttpRequest leave = request("/api/v1/queue" + query(eventId, 1)).DELETE().build();
      assertThat(send(leave).statusCode()).isEqualTo(204);
    }
    HttpResponse<String> left = send(get("/api/v1/queue/status" + query(eventId, 1)));
    assertThat(left.statusCode()).isEqualTo(404);
    assertThat(JsonPath.<Object>read(left.body(), "$.code")).isEqualTo("NOT_IN_QUEUE");
  }

  @Test
  @DisplayName("없는 이벤트는 404, 공개 전이거나 취소된 이벤트는 409로 진입을 거절하고 대기열을 만들지 않는다")
  void enter_whenEventNotEnterable_isRejected() throws Exception {
    HttpResponse<String> missing = enter("999", "1");
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(JsonPath.<Object>read(missing.body(), "$.code")).isEqualTo("NOT_FOUND");
    assertThat(redisTemplate.hasKey("event:999")).as("없는 이벤트는 캐시하지 않는다").isFalse();

    for (String eventStatus : List.of("DRAFT", "CANCELED")) {
      String eventId = createEvent(eventStatus);
      HttpResponse<String> rejected = enter(eventId, "1");
      assertThat(rejected.statusCode()).isEqualTo(409);
      assertThat(JsonPath.<Object>read(rejected.body(), "$.code")).isEqualTo("EVENT_NOT_ON_SALE");
      assertThat(redisTemplate.hasKey("queue:{" + eventId + "}:waiting")).isFalse();
    }
  }

  @Test
  @DisplayName("첫 진입이 이벤트를 캐시에 올리면 다음 진입은 DB를 조회하지 않는다")
  void enter_afterFirstMiss_usesCachedEvent() throws Exception {
    String eventId = createEvent("PUBLISHED");
    assertThat(enter(eventId, "1").statusCode()).isEqualTo(201);

    // 캐시를 쓰지 않는다면 행이 사라진 뒤의 진입은 404가 된다
    jdbcTemplate.update("DELETE FROM events WHERE id = ?", Long.valueOf(eventId));

    assertThat(enter(eventId, "2").statusCode()).isEqualTo(201);
  }

  private String createEvent(String eventStatus) throws Exception {
    HttpResponse<String> response =
        post(
            "/api/v1/events",
            """
            {
              "title": "콘서트",
              "startAt": "2030-01-01T10:00:00Z",
              "endAt": "2030-01-01T12:00:00Z",
              "status": "%s"
            }
            """
                .formatted(eventStatus));
    assertThat(response.statusCode()).isEqualTo(201);
    return JsonPath.read(response.body(), "$.id");
  }

  /** 인자는 JSON 리터럴 그대로 본문에 들어간다. */
  private HttpResponse<String> enter(String eventIdLiteral, String userIdLiteral) throws Exception {
    return post(
        "/api/v1/queue/enter",
        "{\"eventId\":%s,\"userId\":%s}".formatted(eventIdLiteral, userIdLiteral));
  }

  private HttpResponse<String> post(String path, String json) throws Exception {
    return send(
        request(path)
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(json))
            .build());
  }

  private HttpResponse<String> send(HttpRequest request) throws Exception {
    return httpClient.send(request, BodyHandlers.ofString());
  }

  private HttpRequest get(String path) {
    return request(path).GET().build();
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  private static String query(String eventId, long userId) {
    return "?eventId=" + eventId + "&userId=" + userId;
  }
}
