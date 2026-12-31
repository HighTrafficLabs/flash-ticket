package com.flashticket.adapter.in.web.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase.QueueStatusResult;
import com.flashticket.application.port.in.queue.EnterQueueUseCase;
import com.flashticket.application.port.in.queue.LeaveQueueUseCase;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.GlobalExceptionHandler;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * SSE 스트림이 타임아웃이나 클라이언트 이탈로 끝날 때의 뒷정리를 실제 서버에서 검증한다.
 *
 * <p>MockMvc는 서블릿 컨테이너의 타임아웃·연결 끊김 알림을 재현하지 못한다. 저장소는 필요 없으므로 웹 계층만 띄운다.
 */
@SpringBootTest(
    classes = QueueStreamLifecycleTest.WebOnlyApplication.class,
    webEnvironment = WebEnvironment.RANDOM_PORT)
@Timeout(60)
class QueueStreamLifecycleTest {

  private static final String STREAM_PATH = "/api/v1/queue/stream?eventId=10&userId=1";

  @LocalServerPort private int port;
  @Autowired private AsyncDispatchProbe asyncDispatchProbe;

  @MockitoBean private EnterQueueUseCase enterQueueUseCase;
  @MockitoBean private CheckQueuePositionUseCase checkQueuePositionUseCase;
  @MockitoBean private LeaveQueueUseCase leaveQueueUseCase;

  /** 요청 처리와 관련된 로거만 본다. 루트 로거에는 같은 JVM에서 종료 중인 다른 테스트 컨텍스트의 로그가 섞인다. */
  private final List<Logger> webLoggers =
      Stream.of("com.flashticket", "org.springframework.web", "org.apache")
          .map(name -> (Logger) LoggerFactory.getLogger(name))
          .toList();

  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
  private final CompletableFuture<Thread> pollingThread = new CompletableFuture<>();

  @BeforeEach
  void keepUserWaiting() {
    asyncDispatchProbe.reset();
    logs.start();
    webLoggers.forEach(logger -> logger.addAppender(logs));
    given(checkQueuePositionUseCase.checkStatus(10L, 1L))
        .willAnswer(
            invocation -> {
              pollingThread.complete(Thread.currentThread());
              return new QueueStatusResult(QueueStatus.WAITING, new QueuePosition(2, 40, 60));
            });
  }

  @AfterEach
  void detachAppender() {
    webLoggers.forEach(logger -> logger.detachAppender(logs));
  }

  /** 조회 주기를 길게 잡아, 스트림이 끝났는데도 다음 주기까지 잠들어 있는 스레드를 드러낸다. */
  @Nested
  @TestPropertySource(
      properties = {"app.queue.sse.timeout-ms=200", "app.queue.sse.poll-interval-ms=600000"})
  class WhenTimedOut {

    @Test
    @DisplayName("SSE 스트림이 제한 시간에 도달하면 에러 본문·ERROR 로그 없이 닫히고 조회 스레드도 바로 끝난다")
    void stream_endsCleanly() throws Exception {
      HttpRequest request =
          HttpRequest.newBuilder(URI.create("http://localhost:" + port + STREAM_PATH)).build();

      HttpResponse<String> response =
          HttpClient.newHttpClient().send(request, BodyHandlers.ofString());

      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).contains("event:status").doesNotContain("INTERNAL_ERROR");
      assertStreamCleanedUp();
    }
  }

  @Nested
  @TestPropertySource(
      properties = {"app.queue.sse.timeout-ms=600000", "app.queue.sse.poll-interval-ms=20"})
  class WhenClientDisconnects {

    /** 끊김이 쓰기와 플러시 중 어디서 드러나는지에 따라 예외가 달라지므로 여러 번 반복한다. */
    @RepeatedTest(20)
    @DisplayName("SSE 클라이언트가 연결을 끊으면 ERROR 로그 없이 정리되고 조회 스레드도 끝난다")
    void stream_endsQuietly() throws Exception {
      try (Socket socket = new Socket("localhost", port)) {
        String request = "GET " + STREAM_PATH + " HTTP/1.1\r\nHost: localhost\r\n\r\n";
        socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
        var reader =
            new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        assertThat(reader.lines().anyMatch(line -> line.startsWith("data:"))).isTrue();
        // 최초 요청이 스레드를 반납하기 전에 끊으면 컨테이너가 ASYNC 디스패치 없이 연결만 닫는다
        assertThat(asyncDispatchProbe.started).succeedsWithin(Duration.ofSeconds(10));
      }

      assertStreamCleanedUp();
    }
  }

  private void assertStreamCleanedUp() throws Exception {
    assertThat(asyncDispatchProbe.finished).succeedsWithin(Duration.ofSeconds(10));
    assertThat(pollingThread.join().join(Duration.ofSeconds(10))).as("조회 스레드 종료").isTrue();
    assertThat(logs.list)
        .filteredOn(event -> event.getLevel().isGreaterOrEqual(Level.ERROR))
        .extracting(ILoggingEvent::getFormattedMessage)
        .isEmpty();
  }

  /** 다른 통합 테스트의 컴포넌트 스캔에 걸리지 않도록 {@code @Configuration} 계열 어노테이션을 붙이지 않는다. */
  @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
  @Import({QueueController.class, GlobalExceptionHandler.class, AsyncDispatchProbe.class})
  static class WebOnlyApplication {}

  /**
   * 최초 요청이 스레드를 반납한 시점({@code started})과 스트림이 끝나며 일어나는 ASYNC 디스패치가 끝난 시점({@code finished})을 알려 준다.
   * 후자 뒤에 검사해야 늦게 찍히는 로그를 놓치지 않는다.
   */
  static class AsyncDispatchProbe extends OncePerRequestFilter {

    private volatile CompletableFuture<Void> started;
    private volatile CompletableFuture<Void> finished;

    void reset() {
      started = new CompletableFuture<>();
      finished = new CompletableFuture<>();
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
      return false;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      try {
        chain.doFilter(request, response);
      } catch (Exception e) {
        finished.completeExceptionally(e);
        throw e;
      }
      (isAsyncDispatch(request) ? finished : started).complete(null);
    }
  }
}
