package com.flashticket.adapter.in.web.queue;

import com.flashticket.adapter.in.web.queue.dto.QueueEnterRequest;
import com.flashticket.adapter.in.web.queue.dto.QueueEnterResponse;
import com.flashticket.adapter.in.web.queue.dto.QueueStatusResponse;
import com.flashticket.adapter.in.web.queue.dto.QueueStreamErrorPayload;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase.EnterQueueCommand;
import com.flashticket.application.port.in.queue.LeaveQueueUseCase;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * 대기열 REST API.
 *
 * <p>진입({@code POST /enter}), 순번 폴링({@code GET /status}), SSE 스트림({@code GET /stream}), 이탈({@code
 * DELETE})을 제공한다. 인증 연동 전까지는 요청에 {@code userId}를 명시한다.
 */
@RestController
@Validated
@RequestMapping("/api/v1/queue")
public class QueueController {

  /** 저장소 장애가 이 횟수만큼 연속되면 스트림을 끝낸다. */
  private static final int MAX_CONSECUTIVE_FAILURES = 3;

  private final EnterQueueUseCase enterQueueUseCase;
  private final CheckQueuePositionUseCase checkQueuePositionUseCase;
  private final LeaveQueueUseCase leaveQueueUseCase;
  private final long ssePollIntervalMs;
  private final long sseTimeoutMs;

  public QueueController(
      EnterQueueUseCase enterQueueUseCase,
      CheckQueuePositionUseCase checkQueuePositionUseCase,
      LeaveQueueUseCase leaveQueueUseCase,
      @Value("${app.queue.sse.poll-interval-ms:2000}") long ssePollIntervalMs,
      @Value("${app.queue.sse.timeout-ms:300000}") long sseTimeoutMs) {
    this.enterQueueUseCase = enterQueueUseCase;
    this.checkQueuePositionUseCase = checkQueuePositionUseCase;
    this.leaveQueueUseCase = leaveQueueUseCase;
    this.ssePollIntervalMs = ssePollIntervalMs;
    this.sseTimeoutMs = sseTimeoutMs;
  }

  @PostMapping("/enter")
  public ResponseEntity<QueueEnterResponse> enter(
      @RequestBody @Validated QueueEnterRequest request) {
    var entry = enterQueueUseCase.enter(new EnterQueueCommand(request.eventId(), request.userId()));
    URI location =
        URI.create(
            "/api/v1/queue/status?eventId=" + request.eventId() + "&userId=" + request.userId());
    return ResponseEntity.created(location).body(QueueEnterResponse.from(entry));
  }

  @GetMapping("/status")
  public ResponseEntity<QueueStatusResponse> status(
      @RequestParam @NotNull @Positive Long eventId, @RequestParam @NotNull @Positive Long userId) {
    var result = checkQueuePositionUseCase.checkStatus(eventId, userId);
    return ResponseEntity.ok(QueueStatusResponse.from(result.status(), result.position()));
  }

  /** 대기열에서 나간다. 이미 통과한 사용자라면 자리를 반납한다. 대기열에 없는 사용자여도 204를 반환한다. */
  @DeleteMapping
  public ResponseEntity<Void> leave(
      @RequestParam @NotNull @Positive Long eventId, @RequestParam @NotNull @Positive Long userId) {
    leaveQueueUseCase.leave(eventId, userId);
    return ResponseEntity.noContent().build();
  }

  /**
   * 대기열 상태를 주기적으로 {@code status} 이벤트로 전송한다. {@code ELIGIBLE}을 보내면 스트림을 닫는다.
   *
   * <p>대기열에 없거나 저장소 장애가 {@value #MAX_CONSECUTIVE_FAILURES}번 연속되면 {@code queue-error}를 보내고 닫는다.
   * {@code error}는 브라우저 EventSource가 연결 오류에 쓰는 이름이라 피한다. 제한 시간이 되면 이벤트 없이 닫히며, 클라이언트는 다시 연결하면 된다.
   */
  @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter stream(
      @RequestParam @NotNull @Positive Long eventId, @RequestParam @NotNull @Positive Long userId) {
    SseEmitter emitter = new SseEmitter(sseTimeoutMs);
    CountDownLatch ended = new CountDownLatch(1);
    emitter.onTimeout(emitter::complete);
    emitter.onError(e -> ended.countDown());
    emitter.onCompletion(ended::countDown);
    Thread.startVirtualThread(() -> pushQueueStatusLoop(emitter, ended, eventId, userId));
    return emitter;
  }

  /** {@code ended}는 스트림이 어떤 이유로든 끝나면 열린다. 다음 조회를 기다리던 스레드가 이를 보고 바로 끝난다. */
  private void pushQueueStatusLoop(
      SseEmitter emitter, CountDownLatch ended, Long eventId, Long userId) {
    int failures = 0;
    try {
      do {
        try {
          var result = checkQueuePositionUseCase.checkStatus(eventId, userId);
          failures = 0;
          emitter.send(
              SseEmitter.event()
                  .name("status")
                  .data(QueueStatusResponse.from(result.status(), result.position())));
          if (result.status() == QueueStatus.ELIGIBLE) {
            emitter.complete();
            return;
          }
        } catch (ApiException e) {
          failures++;
          if (e.getErrorCode() != ErrorCode.QUEUE_UNAVAILABLE
              || failures >= MAX_CONSECUTIVE_FAILURES) {
            emitter.send(
                SseEmitter.event().name("queue-error").data(QueueStreamErrorPayload.from(e)));
            emitter.complete();
            return;
          }
        }
      } while (!ended.await(ssePollIntervalMs, TimeUnit.MILLISECONDS));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      emitter.completeWithError(e);
    } catch (Exception e) {
      // 클라이언트가 떠난 요청은 서블릿 컨테이너가 정리하므로 여기서 완료시키지 않는다.
      if (!DisconnectedClientHelper.isClientDisconnectedException(e)) {
        emitter.completeWithError(e);
      }
    }
  }
}
