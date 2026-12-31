package com.flashticket.adapter.out.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.flashticket.adapter.out.redis.queue.QueueRedisAdapter;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.EnterResult;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.QueueLookup;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.IntegrationTest;
import com.redis.testcontainers.RedisContainer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/**
 * {@link RedisClientConfig}가 적용된 클라이언트의 재연결 동작을 실제 Redis에서 검증한다.
 *
 * <p>애플리케이션과 Redis 사이에 프록시를 두어, 스크립트가 실행된 뒤 응답만 유실되고 연결이 끊기는 상황을 재현한다.
 */
@IntegrationTest
@Timeout(60)
class RedisClientConfigTest {

  private static final long EVENT_ID = 4040L;

  @Autowired private RedisContainer redisContainer;

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class))
          .withUserConfiguration(RedisClientConfig.class, QueueRedisAdapter.class);

  @Test
  @DisplayName("진입 스크립트가 실행된 뒤 응답이 유실되면 재전송으로 중복 진입이 되지 않고 QUEUE_UNAVAILABLE 로 끝난다")
  void enter_whenReplyLost_isNotReplayed() throws Exception {
    try (var proxy =
        new ReplyDroppingProxy(redisContainer.getHost(), redisContainer.getFirstMappedPort())) {
      runner
          .withPropertyValues(
              "spring.data.redis.host=localhost", "spring.data.redis.port=" + proxy.port())
          .run(
              context -> {
                QueueRedisAdapter adapter = context.getBean(QueueRedisAdapter.class);
                // 스크립트 캐시를 채워 다음 진입이 EVALSHA 한 번으로 끝나게 한다
                assertThat(adapter.enter(QueueEntry.create(EVENT_ID, 1L)))
                    .isEqualTo(new EnterResult.Entered(0));

                proxy.dropNextReplyTo("EVALSHA");

                assertThatThrownBy(() -> adapter.enter(QueueEntry.create(EVENT_ID, 2L)))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getErrorCode())
                    .isEqualTo(ErrorCode.QUEUE_UNAVAILABLE);
                // 503을 받았어도 실제로는 진입돼 있다. 재연결되면 상태 조회로 확인할 수 있다
                await()
                    .atMost(Duration.ofSeconds(10))
                    .ignoreExceptionsInstanceOf(ApiException.class)
                    .until(
                        () -> adapter.find(EVENT_ID, 2L, Instant.now()),
                        new QueueLookup.Waiting(1, 2)::equals);
              });
    }
  }

  @Test
  @DisplayName("재전송 설정을 더해도 application.yml 의 타임아웃은 그대로 적용된다")
  void clientOptions_keepConfiguredTimeouts() {
    runner.run(
        context -> {
          var client = context.getBean(LettuceConnectionFactory.class).getClientConfiguration();
          var options = client.getClientOptions().orElseThrow();

          assertThat(client.getCommandTimeout()).isEqualTo(Duration.ofSeconds(1));
          assertThat(options.getSocketOptions().getConnectTimeout())
              .isEqualTo(Duration.ofSeconds(1));
          assertThat(options.getTimeoutOptions().isTimeoutCommands()).isTrue();
        });
  }

  /** 지정한 명령을 Redis에 전달하되, 응답이 돌아오면 넘겨주지 않고 연결을 끊는 TCP 프록시. 이후의 새 연결은 그대로 중계한다. */
  private static final class ReplyDroppingProxy implements AutoCloseable {

    private final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    private final AtomicReference<String> commandToDrop = new AtomicReference<>();
    private final String redisHost;
    private final int redisPort;

    ReplyDroppingProxy(String redisHost, int redisPort) throws IOException {
      this.redisHost = redisHost;
      this.redisPort = redisPort;
      Thread.startVirtualThread(this::acceptConnections);
    }

    int port() {
      return server.getLocalPort();
    }

    void dropNextReplyTo(String command) {
      commandToDrop.set(command);
    }

    private void acceptConnections() {
      try {
        while (true) {
          Socket client = server.accept();
          Socket redis = new Socket(redisHost, redisPort);
          AtomicBoolean dropping = new AtomicBoolean();
          Thread.startVirtualThread(() -> relayRequests(client, redis, dropping));
          Thread.startVirtualThread(() -> relayReplies(redis, client, dropping));
        }
      } catch (IOException e) {
        // close()로 서버 소켓이 닫히면 끝난다
      }
    }

    private void relayRequests(Socket client, Socket redis, AtomicBoolean dropping) {
      try (client;
          redis) {
        byte[] buffer = new byte[8192];
        for (int n; (n = client.getInputStream().read(buffer)) != -1; ) {
          String command = commandToDrop.get();
          if (command != null
              && new String(buffer, 0, n, StandardCharsets.UTF_8).contains(command)) {
            commandToDrop.set(null);
            dropping.set(true);
          }
          redis.getOutputStream().write(buffer, 0, n);
        }
      } catch (IOException e) {
        // 어느 한쪽이 끊기면 중계를 끝낸다
      }
    }

    private void relayReplies(Socket redis, Socket client, AtomicBoolean dropping) {
      try (redis;
          client) {
        byte[] buffer = new byte[8192];
        for (int n; (n = redis.getInputStream().read(buffer)) != -1 && !dropping.get(); ) {
          client.getOutputStream().write(buffer, 0, n);
        }
      } catch (IOException e) {
        // 어느 한쪽이 끊기면 중계를 끝낸다
      }
    }

    @Override
    public void close() throws IOException {
      server.close();
    }
  }
}
