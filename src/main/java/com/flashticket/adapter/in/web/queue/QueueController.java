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
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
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

  /** 대기열 상태를 주기적으로 {@code text/event-stream}으로 전송한다. {@code ELIGIBLE}이 되면 한 번 더 보낸 뒤 스트림을 닫는다. */
  @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter stream(
      @RequestParam @NotNull @Positive Long eventId, @RequestParam @NotNull @Positive Long userId) {
    SseEmitter emitter = new SseEmitter(sseTimeoutMs);
    Thread.startVirtualThread(() -> pushQueueStatusLoop(emitter, eventId, userId));
    return emitter;
  }

  private void pushQueueStatusLoop(SseEmitter emitter, Long eventId, Long userId) {
    try {
      while (true) {
        try {
          var result = checkQueuePositionUseCase.checkStatus(eventId, userId);
          emitter.send(
              SseEmitter.event()
                  .name("status")
                  .data(QueueStatusResponse.from(result.status(), result.position())));
          if (result.status() == QueueStatus.ELIGIBLE) {
            emitter.complete();
            return;
          }
        } catch (ApiException e) {
          emitter.send(SseEmitter.event().name("error").data(QueueStreamErrorPayload.from(e)));
          emitter.complete();
          return;
        }
        Thread.sleep(ssePollIntervalMs);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      emitter.completeWithError(e);
    } catch (Exception e) {
      emitter.completeWithError(e);
    }
  }
}
